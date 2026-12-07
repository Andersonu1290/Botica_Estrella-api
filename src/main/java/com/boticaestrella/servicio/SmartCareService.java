package com.boticaestrella.servicio;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.boticaestrella.dto.OcrResponseDTO;
import com.boticaestrella.evento.TratamientoPautaActualizadaEvent;
import com.boticaestrella.evento.TratamientoRegistradoEvent;
import com.boticaestrella.modelo.Producto;
import com.boticaestrella.modelo.TomaTratamiento;
import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.repository.DetalleVentaClienteRepository;
import com.boticaestrella.repository.ProductoRepository;
import com.boticaestrella.repository.TomaTratamientoRepository;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class SmartCareService {

    private static final List<String> MODELOS = List.of(
            "gemini-4-hydrogen",      // principal
            "gemini-3.8-flash",       // respaldo 1
            "gemini-3.6-flash"       // respaldo 2
    );

    private static final int MAX_INTENTOS_POR_MODELO = 3;
    private static final String ESTADO_ARCHIVADO = "ARCHIVADO";

    private final TratamientoSmartCareRepository smartCareRepository;
    private final TomaTratamientoRepository tomaTratamientoRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final DetalleVentaClienteRepository detalleVentaRepository;
    private final ProductoRepository productoRepository;
    private final Clock relojNegocio;
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    @Value("${gemini.api.key}")
    private String geminiApiKey;

    public SmartCareService(TratamientoSmartCareRepository smartCareRepository, 
                            TomaTratamientoRepository tomaTratamientoRepository,
                            ApplicationEventPublisher eventPublisher,
                            DetalleVentaClienteRepository detalleVentaRepository,
                            ProductoRepository productoRepository,
                            Clock relojNegocio) {
        this.smartCareRepository = smartCareRepository;
        this.tomaTratamientoRepository = tomaTratamientoRepository;
        this.eventPublisher = eventPublisher;
        this.detalleVentaRepository = detalleVentaRepository;
        this.productoRepository = productoRepository;
        this.relojNegocio = relojNegocio;
    }

    // =====================================================================
    // OCR con Gemini
    // =====================================================================
    public OcrResponseDTO procesarOcr(MultipartFile imagenReceta) throws Exception {
        if (imagenReceta == null || imagenReceta.isEmpty()) {
            throw new Exception("La imagen de la receta es obligatoria.");
        }

        String base64Image = Base64.getEncoder().encodeToString(imagenReceta.getBytes());
        String mimeType = imagenReceta.getContentType();

        if (mimeType == null || !mimeType.startsWith("image/")) {
            mimeType = "image/jpeg";
        }
        mimeType = mimeType.split(";")[0]; 

        // Extraemos cada medicamento por separado para poder registrar tratamientos individuales.
        String requestBody = """
        {
          "contents": [
            {
              "parts": [
                {
                  "text": "Analiza toda la receta médica, impresa o manuscrita. Extrae TODOS los medicamentos prescritos; crea un elemento independiente por cada medicamento y no combines sus datos. Para cada uno extrae nombre, dosis, unidad, cantidad por toma, frecuencia en horas y cantidad total. Ignora datos del paciente, diagnóstico e instrucciones generales. Si un dato numérico no aparece o no se puede leer, usa 0. Conserva el texto detectado en textoCrudo. No uses markdown."
                },
                {
                  "inlineData": {
                    "mimeType": "%s",
                    "data": "%s"
                  }
                }
              ]
            }
          ],
          "generationConfig": {
            "responseMimeType": "application/json",
            "responseSchema": {
              "type": "OBJECT",
              "properties": {
                "medicamentos": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "nombreMedicamento": { "type": "STRING", "description": "Nombre de este medicamento" },
                      "dosis": { "type": "STRING", "description": "Concentración, ej: 500 mg" },
                      "unidadMedida": { "type": "STRING", "description": "Unidad, ej: tableta, cápsula o ml" },
                      "cantidadPorToma": { "type": "INTEGER", "description": "Unidades de este medicamento en cada toma" },
                      "frecuenciaHoras": { "type": "INTEGER", "description": "Intervalo en horas, ej: c/8h = 8" },
                      "cantidad": { "type": "INTEGER", "description": "Cantidad total prescrita de este medicamento" }
                    },
                    "required": ["nombreMedicamento", "dosis", "unidadMedida", "cantidadPorToma", "frecuenciaHoras", "cantidad"]
                  }
                },
                "textoCrudo": { "type": "STRING", "description": "Texto literal detectado en la receta" }
              },
              "required": ["medicamentos", "textoCrudo"]
            }
          }
        }
        """.formatted(mimeType, base64Image);

        HttpResponse<String> response = llamarGemini(requestBody);
        int status = response.statusCode();

        if (status != 200) {
            if (status == 503 || status == 429 || status == 500) {
                throw new Exception("El servicio de lectura de recetas está saturado. Intenta de nuevo en unos minutos.");
            }
            throw new Exception("Rechazo de Google IA (HTTP " + status + "): " + response.body());
        }

        JsonNode rootNode = objectMapper.readTree(response.body());
        JsonNode candidates = rootNode.path("candidates");

        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new Exception("La IA no devolvió resultados. Intenta con una foto más clara de la receta.");
        }

        String jsonExtraido = candidates.get(0)
                .path("content").path("parts").path(0)
                .path("text").asText("");

        jsonExtraido = limpiarJson(jsonExtraido);

        JsonNode datosMedicos;
        try {
            datosMedicos = objectMapper.readTree(jsonExtraido);
        } catch (Exception e) {
            throw new Exception("No se pudo interpretar la respuesta de la IA. Intenta con otra foto.");
        }

        List<OcrResponseDTO.MedicamentoDTO> medicamentos = new ArrayList<>();
        JsonNode listaMedicamentos = datosMedicos.path("medicamentos");
        if (listaMedicamentos.isArray()) {
            for (JsonNode medicamento : listaMedicamentos) {
                String nombre = medicamento.path("nombreMedicamento").asText("").trim();
                if (!nombre.isEmpty()) {
                    medicamentos.add(new OcrResponseDTO.MedicamentoDTO(
                            nombre,
                            medicamento.path("dosis").asText("No especificada"),
                            medicamento.path("unidadMedida").asText("unidad"),
                            medicamento.path("cantidadPorToma").asInt(1),
                            medicamento.path("frecuenciaHoras").asInt(0),
                            medicamento.path("cantidad").asInt(0)
                    ));
                }
            }
        }

        if (medicamentos.isEmpty()) {
            throw new Exception("No se identificaron medicamentos en la receta. Intenta con una imagen más clara.");
        }

        OcrResponseDTO.MedicamentoDTO primero = medicamentos.get(0);
        return new OcrResponseDTO(
                primero.nombreMedicamento(),
                primero.dosis(),
                primero.unidadMedida(),
                primero.cantidadPorToma(),
                primero.frecuenciaHoras(),
                primero.cantidad(),
                datosMedicos.path("textoCrudo").asText(""),
                true,
                medicamentos
        );
    }

    private HttpResponse<String> llamarGemini(String requestBody) throws Exception {
        HttpResponse<String> response = null;
        HttpResponse<String> ultimaTemporal = null;

        for (String modelo : MODELOS) {
            for (int intento = 1; intento <= MAX_INTENTOS_POR_MODELO; intento++) {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + modelo + ":generateContent"))
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", geminiApiKey) 
                        .timeout(Duration.ofSeconds(60))
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                try {
                    response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ie;
                } catch (Exception e) {
                    if (intento < MAX_INTENTOS_POR_MODELO) {
                        Thread.sleep(1000L * intento);
                        continue;
                    }
                    break; 
                }

                int status = response.statusCode();
                if (status == 200) return response;
                if (status == 404) break;

                boolean temporal = status == 503 || status == 429 || status == 500;
                if (!temporal) return response;

                ultimaTemporal = response;
                if (intento < MAX_INTENTOS_POR_MODELO) {
                    Thread.sleep(1000L * intento); 
                }
            }
        }

        if (ultimaTemporal != null) return ultimaTemporal; 
        if (response == null) throw new Exception("No se pudo conectar con el servicio de IA. Revisa tu conexión a internet.");
        
        return response;
    }

    private String limpiarJson(String texto) {
        if (texto == null) return "{}";
        String t = texto.trim();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        }
        return t.isEmpty() ? "{}" : t;
    }

    // =====================================================================
    // Registro y Cronograma de Tratamientos (Core Lógico)
    // =====================================================================
    @Transactional(rollbackFor = Exception.class)
    public TratamientoSmartCare registrarTratamiento(TratamientoSmartCare tratamiento) throws Exception {
        validarPautaParaRegistro(tratamiento);

        if (!tratamiento.isValidadoPorUsuario()) {
            throw new Exception("Seguridad Clínica: El paciente debe confirmar manualmente que los datos extraídos coinciden con la receta física.");
        }

        // =========================================================
        // BLOQUEO POR STOCK COMPROMETIDO / INSUFICIENTE
        // =========================================================
        if (tratamiento.getIdProducto() != null) {
            Producto producto = obtenerProductoConPresentacion(tratamiento.getIdProducto());
            validarCompatibilidadPresentacion(tratamiento.getUnidadMedida(), producto);
            int cantidadRequerida = convertirCantidad(
                    tratamiento.getCantidadInicial(),
                    tratamiento.getUnidadMedida(),
                    producto.getUnidadContenido());
            int stockLibre = calcularStockLibre(tratamiento.getIdUsuario(), tratamiento.getIdProducto());

            if (stockLibre <= 0) {
                throw new Exception("STOCK COMPROMETIDO: Tus unidades físicas ya están reservadas para otro "
                        + "tratamiento activo. Debes realizar una compra para iniciar este nuevo tratamiento.");
            }

            if (cantidadRequerida > stockLibre) {
                throw new Exception("STOCK INSUFICIENTE: Intentas registrar un tratamiento de "
                        + cantidadRequerida + " " + producto.getUnidadContenido() + ", pero solo tienes "
                        + stockLibre + " " + producto.getUnidadContenido()
                        + " libres en tu Botiquín (el resto está reservado para otros tratamientos activos). "
                        + "¡Debes comprar más antes de iniciar este tratamiento!");
            }
        }

        int cantidadToma = tratamiento.getCantidadPorToma();
        int frecuencia = tratamiento.getFrecuenciaHoras();

        // 1. Cálculo matemático de duraciones
        int totalTomasPosibles = tratamiento.getCantidadInicial() / cantidadToma;
        double tomasPorDia = 24.0 / frecuencia;
        int diasDuracionTotal = (int) (totalTomasPosibles / tomasPorDia);

        LocalDate fechaAgotamiento = tratamiento.getFechaInicio().plusDays(diasDuracionTotal);
        tratamiento.setFechaAgotamiento(fechaAgotamiento);

        long diasRestantes = ChronoUnit.DAYS.between(LocalDate.now(relojNegocio), fechaAgotamiento);
        tratamiento.setDiasRestantes((int) Math.max(0, diasRestantes));
        tratamiento.setStockActual(tratamiento.getCantidadInicial());

        // 2. Persistir tratamiento para obtener su ID Primario
        TratamientoSmartCare guardado = smartCareRepository.save(tratamiento);

        // 3. Creación del cronograma estricto en la tabla 'tomas_tratamiento'
        List<TomaTratamiento> cronograma = new ArrayList<>();
        LocalDateTime primeraToma = LocalDateTime.of(
                tratamiento.getFechaInicio(),
                LocalTime.parse(tratamiento.getHoraPrimeraDosis()));

        for (int i = 0; i < totalTomasPosibles; i++) {
            LocalDateTime fechaHoraProgramada = i == 0
                    ? primeraToma
                    : primeraToma.plusHours((long) frecuencia * i);

            TomaTratamiento toma = new TomaTratamiento();
            toma.setIdTratamiento(guardado.getIdTratamiento());
            toma.setFechaHoraProgramada(fechaHoraProgramada);
            toma.setEstado("PENDIENTE");
            
            cronograma.add(toma);
        }

        tomaTratamientoRepository.saveAll(cronograma);
        eventPublisher.publishEvent(new TratamientoRegistradoEvent(guardado.getIdTratamiento()));

        return guardado;
    }

    public List<TratamientoSmartCare> listarHistorialPaciente(int idUsuario) {
        List<TratamientoSmartCare> tratamientos = smartCareRepository.findByIdUsuario(idUsuario).stream()
                .filter(tratamiento -> !ESTADO_ARCHIVADO.equals(tratamiento.getEstado()))
                .toList();

        for (TratamientoSmartCare t : tratamientos) {
            double diasCoberturaActual = calcularCoberturaEnDias(t);
            int diasRestantesCalculados = (int) Math.floor(diasCoberturaActual);
            t.setDiasCobertura(Double.isFinite(diasCoberturaActual) ? diasCoberturaActual : null);
            t.setDiasRestantes(diasRestantesCalculados);
            // Solo es crítico si aún sigue ACTIVO
            t.setAlertaCritica(diasCoberturaActual <= 3 && "ACTIVO".equals(t.getEstado()));
            if ("ACTIVO".equals(t.getEstado())) {
                tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(t.getIdTratamiento())
                        .stream()
                        .filter(toma -> "PENDIENTE".equals(toma.getEstado()))
                        .map(TomaTratamiento::getFechaHoraProgramada)
                        .findFirst()
                        .ifPresent(t::setProximaToma);
            }
        }

        return tratamientos;
    }

    @Transactional(readOnly = true)
    public Optional<String> obtenerCorreoPacienteParaAlerta(int idTratamiento) {
        return smartCareRepository.findCorreoUsuarioParaAlerta(idTratamiento);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void registrarEnvioAlertaExitoso(int idTratamiento) throws Exception {
        TratamientoSmartCare tratamiento = smartCareRepository.findById(idTratamiento)
                .orElseThrow(() -> new Exception("El tratamiento no existe."));

        if (!"ACTIVO".equals(tratamiento.getEstado())) {
            throw new Exception("Solo se pueden registrar alertas de tratamientos activos.");
        }

        tratamiento.setAlertaEnviada(true);
        smartCareRepository.save(tratamiento);
    }

    // =====================================================================
    // FASE 2: GESTIÓN DE CICLO DE VIDA (CRUD) Y CONSUMO
    // =====================================================================

    // 1. Archivar el tratamiento sin perder el historial de consumo
    @Transactional(rollbackFor = Exception.class)
    public void eliminarTratamiento(int idTratamiento, int idUsuario) throws Exception {
        TratamientoSmartCare tratamiento = smartCareRepository.findById(idTratamiento)
                .orElseThrow(() -> new Exception("El tratamiento no existe."));

        if (tratamiento.getIdUsuario() != idUsuario) {
            throw new Exception("Acceso denegado. Este tratamiento no te pertenece.");
        }

        tratamiento.setEstado(ESTADO_ARCHIVADO);
        smartCareRepository.save(tratamiento);
    }

    // 2. Registrar el consumo de un medicamento ("Tomé mi dosis")
    @Transactional(rollbackFor = Exception.class)
    public TratamientoSmartCare registrarToma(int idTratamiento, int idUsuario) throws Exception {
        TratamientoSmartCare tratamiento = smartCareRepository.findById(idTratamiento)
                .orElseThrow(() -> new Exception("El tratamiento no existe."));

        if (tratamiento.getIdUsuario() != idUsuario) {
            throw new Exception("Acceso denegado.");
        }

        if (tratamiento.getStockActual() < tratamiento.getCantidadPorToma()) {
            throw new Exception("No tienes suficiente stock en tu botiquín para registrar esta toma. ¡Compra más!");
        }

        // Solo una toma pendiente puede confirmar el consumo y descontar unidades.
        List<TomaTratamiento> tomas = tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(idTratamiento);
        TomaTratamiento tomaRegistrada = tomas.stream()
                .filter(toma -> "PENDIENTE".equals(toma.getEstado()))
                .findFirst()
                .orElseThrow(() -> new Exception("No hay tomas pendientes para registrar."));

        tratamiento.setStockActual(tratamiento.getStockActual() - tratamiento.getCantidadPorToma());
        LocalDateTime fechaHoraReal = LocalDateTime.now(relojNegocio);
        tomaRegistrada.setEstado("TOMADO");
        tomaRegistrada.setFechaHoraReal(fechaHoraReal);
        tomaTratamientoRepository.save(tomaRegistrada);

        // 3. Finalizamos cuando ya no queda otra dosis completa o se confirmó todo el cronograma.
        long totalTomas = tomaTratamientoRepository.countByIdTratamiento(idTratamiento);
        long tomasConfirmadas = tomaTratamientoRepository.countByIdTratamientoAndEstado(idTratamiento, "TOMADO");
        if (tratamiento.getStockActual() < tratamiento.getCantidadPorToma()
                || (totalTomas > 0 && tomasConfirmadas >= totalTomas)) {
            // No le alcanza. El tratamiento se acabó oficialmente.
            tratamiento.setEstado("FINALIZADO");
            tratamiento.setDiasRestantes(0);
            
            // Limpiamos cualquier alarma pendiente restante en la BD para evitar basura
            for (TomaTratamiento toma : tomas) {
                if ("PENDIENTE".equals(toma.getEstado())) {
                    tomaTratamientoRepository.delete(toma);
                }
            }
        } else {
            // 4. La próxima dosis se cuenta desde cuando el paciente realmente tomó esta.
            int frecuenciaHoras = Math.max(1, tratamiento.getFrecuenciaHoras());
            LocalDateTime proximaToma = fechaHoraReal.plusHours(frecuenciaHoras);
            for (TomaTratamiento toma : tomas) {
                if ("PENDIENTE".equals(toma.getEstado())) {
                    toma.setFechaHoraProgramada(proximaToma);
                    tomaTratamientoRepository.save(toma);
                    proximaToma = proximaToma.plusHours(frecuenciaHoras);
                }
            }

            // 5. Si aún le queda medicina, recalculamos los días restantes de forma normal
            double tomasPorDia = 24.0 / (tratamiento.getFrecuenciaHoras() > 0 ? tratamiento.getFrecuenciaHoras() : 24);
            int diasDuracionRestante = (int) (tratamiento.getStockActual() / (tomasPorDia * tratamiento.getCantidadPorToma()));
            tratamiento.setFechaAgotamiento(LocalDate.now(relojNegocio).plusDays(diasDuracionRestante));
            tratamiento.setDiasRestantes(diasDuracionRestante);
        }

        return smartCareRepository.save(tratamiento);
    }

    public double calcularAdherenciaGeneral(int idUsuario) {
        List<TratamientoSmartCare> tratamientos = smartCareRepository.findByIdUsuario(idUsuario);
        if (tratamientos.isEmpty()) {
            return 0.0;
        }

        long totalEsperadas = 0;
        long totalConfirmadas = 0;

        for (TratamientoSmartCare tratamiento : tratamientos) {
            totalEsperadas += tratamiento.getCantidadInicial();
            long tomasConfirmadas = tomaTratamientoRepository.countByIdTratamientoAndEstado(
                    tratamiento.getIdTratamiento(), "TOMADO");
            totalConfirmadas += tomasConfirmadas * tratamiento.getCantidadPorToma();
        }

        if (totalEsperadas == 0) {
            return 0.0;
        }

        double adherencia = ((double) totalConfirmadas / totalEsperadas) * 100;
        return Math.round(adherencia * 10.0) / 10.0;
    }

    // 3. Modificar la pauta médica (Update)
    @Transactional(rollbackFor = Exception.class)
    public TratamientoSmartCare actualizarTratamiento(int idTratamiento, TratamientoSmartCare datosNuevos, int idUsuario) throws Exception {
        validarPautaParaActualizacion(datosNuevos);
        TratamientoSmartCare existente = smartCareRepository.findById(idTratamiento)
                .orElseThrow(() -> new Exception("El tratamiento no existe."));

        if (existente.getIdUsuario() != idUsuario) {
            throw new Exception("Acceso denegado.");
        }
        if (existente.getIdProducto() != null) {
            if (!normalizarUnidad(existente.getUnidadMedida())
                    .equals(normalizarUnidad(datosNuevos.getUnidadMedida()))) {
                throw new IllegalArgumentException(
                        "No se puede cambiar la unidad de un tratamiento vinculado porque su stock ya está registrado en esa unidad.");
            }
            validarCompatibilidadPresentacion(
                    datosNuevos.getUnidadMedida(), obtenerProductoConPresentacion(existente.getIdProducto()));
        }

        double coberturaPrevia = calcularCoberturaEnDias(existente);

        // Modificamos únicamente los datos de la pauta médica, NO la fecha de inicio ni cantidad comprada
        existente.setDosis(datosNuevos.getDosis());
        existente.setFrecuenciaHoras(datosNuevos.getFrecuenciaHoras());
        existente.setCantidadPorToma(datosNuevos.getCantidadPorToma());
        existente.setUnidadMedida(datosNuevos.getUnidadMedida());

        // Recalculamos cuántos días le va a durar el stock que le queda, basándonos en la nueva frecuencia médica
        double tomasPorDia = 24.0 / (existente.getFrecuenciaHoras() > 0 ? existente.getFrecuenciaHoras() : 24);
        int diasDuracionRestante = (int) (existente.getStockActual() / (tomasPorDia * existente.getCantidadPorToma()));
        double coberturaActual = calcularCoberturaEnDias(existente);
        
        existente.setFechaAgotamiento(LocalDate.now(relojNegocio).plusDays(diasDuracionRestante));
        existente.setDiasRestantes(diasDuracionRestante);
        boolean entraEnUmbralAlerta = coberturaPrevia > 3.0 && coberturaActual <= 3.0;
        if (coberturaActual > 3.0 || entraEnUmbralAlerta) {
            existente.setAlertaEnviada(false);
        }

        TratamientoSmartCare actualizado = smartCareRepository.save(existente);
        eventPublisher.publishEvent(new TratamientoPautaActualizadaEvent(idTratamiento));
        return actualizado;
    }

    @Transactional(rollbackFor = Exception.class)
    public void reponerTratamientoDesdeCompra(int idUsuario, int idProducto, int unidadesCompradas) {
        if (unidadesCompradas <= 0) {
            throw new IllegalArgumentException("La cantidad comprada debe ser mayor que cero.");
        }

        List<TratamientoSmartCare> tratamientos = smartCareRepository
                .findActivosByUsuarioAndProducto(idUsuario, idProducto);
        if (tratamientos.isEmpty()) {
            return;
        }

        TratamientoSmartCare tratamiento = tratamientos.stream()
                .min(Comparator.comparing(TratamientoSmartCare::getFechaAgotamiento)
                        .thenComparing(TratamientoSmartCare::getIdTratamiento))
                .orElseThrow();

        int unidadesPorToma = tratamiento.getCantidadPorToma();
        if (unidadesPorToma <= 0) {
            throw new IllegalStateException("El tratamiento tiene una cantidad por toma inválida.");
        }

        Producto producto = obtenerProductoConPresentacion(idProducto);
        int cantidadRepuesta = Math.multiplyExact(
                unidadesCompradas,
                convertirCantidad(producto.getContenidoEnvase(), producto.getUnidadContenido(),
                        tratamiento.getUnidadMedida()));
        int cantidadInicialAnterior = tratamiento.getCantidadInicial();
        int cantidadInicialNueva = Math.addExact(cantidadInicialAnterior, cantidadRepuesta);
        tratamiento.setCantidadInicial(cantidadInicialNueva);
        tratamiento.setStockActual(Math.addExact(tratamiento.getStockActual(), cantidadRepuesta));

        List<TomaTratamiento> tomas = tomaTratamientoRepository
                .findByIdTratamientoOrderByFechaHoraProgramadaAsc(tratamiento.getIdTratamiento());
        LocalDateTime ahora = LocalDateTime.now(relojNegocio).withNano(0);
        LocalDateTime ultimaTomaPendiente = tomas.stream()
                .filter(toma -> "PENDIENTE".equals(toma.getEstado()))
                .map(TomaTratamiento::getFechaHoraProgramada)
                .max(Comparator.naturalOrder())
                .orElse(null);

        int frecuenciaHoras = Math.max(1, tratamiento.getFrecuenciaHoras());
        LocalDateTime proximaToma = ultimaTomaPendiente == null || ultimaTomaPendiente.isBefore(ahora)
                ? ahora
                : ultimaTomaPendiente.plusHours(frecuenciaHoras);
        List<TomaTratamiento> nuevasTomas = new ArrayList<>();
        int cantidadNuevasTomas = (cantidadInicialNueva / unidadesPorToma)
                - (cantidadInicialAnterior / unidadesPorToma);
        for (int i = 0; i < cantidadNuevasTomas; i++) {
            TomaTratamiento nuevaToma = new TomaTratamiento();
            nuevaToma.setIdTratamiento(tratamiento.getIdTratamiento());
            nuevaToma.setFechaHoraProgramada(proximaToma);
            nuevaToma.setEstado("PENDIENTE");
            nuevasTomas.add(nuevaToma);
            proximaToma = proximaToma.plusHours(frecuenciaHoras);
        }

        if (!nuevasTomas.isEmpty()) {
            tomaTratamientoRepository.saveAll(nuevasTomas);
        }

        int frecuenciaParaCalculo = tratamiento.getFrecuenciaHoras() > 0
                ? tratamiento.getFrecuenciaHoras()
                : 24;
        double tomasPorDia = 24.0 / frecuenciaParaCalculo;
        int diasDuracionRestante = (int) (tratamiento.getStockActual()
                / (tomasPorDia * unidadesPorToma));
        tratamiento.setFechaAgotamiento(LocalDate.now(relojNegocio).plusDays(diasDuracionRestante));
        tratamiento.setDiasRestantes(Math.max(0, diasDuracionRestante));
        if (diasDuracionRestante > 3) {
            tratamiento.setAlertaEnviada(false);
        }

        smartCareRepository.save(tratamiento);
    }

    // =====================================================================
    // BOTIQUÍN VIRTUAL (Stock real comprado por el paciente)
    // =====================================================================

    /**
     * Stock libre expresado en la unidad de consumo del producto, no en envases de venta.
     */
    public int calcularStockLibre(int idUsuario, int idProducto) {
        Producto producto = obtenerProductoConPresentacion(idProducto);
        return calcularResumenStock(idUsuario, producto).stockLibre();
    }

    private int aEntero(Object valor) {
        return (valor != null) ? ((Number) valor).intValue() : 0;
    }

    // Se mantiene el nombre anterior por si otro controlador/servicio lo llama
    public int calcularStockRealComprado(int idUsuario, int idProducto) {
        return calcularStockLibre(idUsuario, idProducto);
    }

    @Transactional(rollbackFor = Exception.class)
    public TratamientoSmartCare finalizarTratamiento(int idTratamiento, int idUsuario) throws Exception {
        TratamientoSmartCare tratamiento = smartCareRepository.findById(idTratamiento)
                .orElseThrow(() -> new Exception("El tratamiento no existe."));

        if (tratamiento.getIdUsuario() != idUsuario) {
            throw new Exception("Acceso denegado.");
        }

        tratamiento.setEstado("FINALIZADO");
        
        // MAGIA DE INVENTARIO: Si finaliza el tratamiento, borramos las alarmas PENDIENTES.
        // Esto "libera" automáticamente las pastillas sobrantes y las devuelve al Botiquín Virtual.
        List<TomaTratamiento> tomas = tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(idTratamiento);
        for (TomaTratamiento toma : tomas) {
            if ("PENDIENTE".equals(toma.getEstado())) {
                tomaTratamientoRepository.delete(toma);
            }
        }

        return smartCareRepository.save(tratamiento);
    }

    public List<Map<String, Object>> obtenerBotiquinPaciente(int idUsuario) {
        List<Object> idsProductos = detalleVentaRepository.findProductosCompradosByUsuario(idUsuario);
        List<Map<String, Object>> botiquin = new ArrayList<>();
        
        if (idsProductos == null || idsProductos.isEmpty()) {
            return botiquin;
        } 
        
        for (Object obj : idsProductos) {
            if (obj == null) continue;
            
            int idProd = ((Number) obj).intValue();
            Producto p = productoRepository.findById(idProd).orElse(null);
            
            if (p != null) {
                ResumenStockBotiquin resumen = calcularResumenStock(idUsuario, p);
                
                Map<String, Object> item = new HashMap<>();
                item.put("idProducto", p.getIdProducto());
                item.put("codigoSKU", p.getCodigoSKU());
                item.put("nombre", p.getNombre());
                item.put("totalComprado", resumen.envasesComprados());
                item.put("totalConsumido", resumen.cantidadConsumida());
                item.put("totalReservado", resumen.cantidadReservada());
                item.put("stockLibre", resumen.stockLibre());
                item.put("contenidoEnvase", p.getContenidoEnvase());
                item.put("unidadContenido", p.getUnidadContenido());
                item.put("tipoEnvase", p.getTipoEnvase());
                item.put("presentacionConfigurada", resumen.presentacionConfigurada());
                
                botiquin.add(item);
            }
        }
        
        return botiquin;
    }

    // =====================================================================
    // SISTEMA DE NOTIFICACIONES CON MATEMÁTICA AVANZADA (In-App)
    // =====================================================================
    public List<Map<String, Object>> obtenerNotificacionesPaciente(int idUsuario) {
        List<Map<String, Object>> notificaciones = new ArrayList<>();
        
        // Obtenemos solo los tratamientos ACTIVOS
        List<TratamientoSmartCare> tratamientos = smartCareRepository.findByIdUsuario(idUsuario)
                .stream().filter(t -> "ACTIVO".equals(t.getEstado())).toList();
        
        LocalDateTime ahora = LocalDateTime.now(relojNegocio);

        for (TratamientoSmartCare t : tratamientos) {
            
            // ---------------------------------------------------------
            // LÓGICA 1: MATEMÁTICA DE PROYECCIÓN DE INVENTARIO
            // ---------------------------------------------------------
            // Calculamos exactamente cuántas unidades consume al día
            double diasCobertura = calcularCoberturaEnDias(t);

            if (t.getStockActual() <= 0) {
                Map<String, Object> notifAgotado = new HashMap<>();
                notifAgotado.put("id", "AGOTADO-" + t.getIdTratamiento());
                notifAgotado.put("tipo", "AGOTADO");
                notifAgotado.put("titulo", "Sin unidades disponibles");
                notifAgotado.put("mensaje", "Este tratamiento ya no tiene stock asignado de "
                        + t.getNombreMedicamento() + ". Revisa tu botiquín para comprobar si hay unidades libres.");
                notifAgotado.put("fecha", ahora);
                notificaciones.add(notifAgotado);
            } else if (diasCobertura <= 3.0) {
                Map<String, Object> notifStock = new HashMap<>();
                notifStock.put("id", "STOCK-" + t.getIdTratamiento());
                notifStock.put("tipo", "ALERTA_STOCK");
                notifStock.put("titulo", "Revisa tu reposición");
                String cobertura = diasCobertura < 1
                        ? "menos de 1 día"
                        : (int) Math.floor(diasCobertura) + ((int) Math.floor(diasCobertura) == 1 ? " día" : " días");
                notifStock.put("mensaje", "A este tratamiento le quedan "
                        + formatearCantidad(t.getStockActual(), t.getUnidadMedida()) + " de "
                        + t.getNombreMedicamento() + ", con cobertura estimada de " + cobertura
                        + ". Revisa Mi Botiquín para comprobar si tienes unidades libres.");
                notifStock.put("fecha", ahora);
                notificaciones.add(notifStock);
            }

            // ---------------------------------------------------------
            // LÓGICA 2: MATEMÁTICA DE INTERVALOS DE TIEMPO (TOMAS)
            // ---------------------------------------------------------
            List<TomaTratamiento> tomas = tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(t.getIdTratamiento());
            
            for (TomaTratamiento toma : tomas) {
                if ("PENDIENTE".equals(toma.getEstado())) {
                    LocalDateTime programada = toma.getFechaHoraProgramada();
                    
                    // Calculamos la diferencia exacta en minutos entre AHORA y la HORA PROGRAMADA
                    long minutosDiferencia = java.time.Duration.between(ahora, programada).toMinutes();

                    if (minutosDiferencia < 0) {
                        long minutosAtraso = Math.abs(minutosDiferencia);

                        Map<String, Object> notifAtraso = new HashMap<>();
                        notifAtraso.put("id", "ATRASO-" + toma.getIdToma());
                        notifAtraso.put("tipo", "DOSIS_ATRASADA");
                        notifAtraso.put("titulo", "Tienes una toma pendiente");
                        notifAtraso.put("mensaje", "La toma programada de "
                                + formatearCantidad(t.getCantidadPorToma(), t.getUnidadMedida())
                                + " de " + t.getNombreMedicamento() + " fue hace "
                                + formatearTiempo(minutosAtraso) + ". Si ya la tomaste, puedes registrarla. "
                                + "Si no, sigue la pauta indicada y no dupliques dosis.");
                        notifAtraso.put("fecha", programada);
                        notificaciones.add(notifAtraso);
                        
                    } else if (minutosDiferencia <= 120) { 
                        String tiempoHastaToma = minutosDiferencia == 0
                                ? "ahora"
                                : "en " + formatearTiempo(minutosDiferencia);
                        Map<String, Object> notifProxima = new HashMap<>();
                        notifProxima.put("id", "PROXIMA-" + toma.getIdToma());
                        notifProxima.put("tipo", "DOSIS_PROXIMA");
                        notifProxima.put("titulo", "Próxima toma " + tiempoHastaToma);
                        notifProxima.put("mensaje", "Ten a mano "
                                + formatearCantidad(t.getCantidadPorToma(), t.getUnidadMedida())
                                + " de " + t.getNombreMedicamento()
                                + " según la pauta registrada.");
                        notifProxima.put("fecha", programada);
                        notificaciones.add(notifProxima);
                    }
                    // IMPORTANTE: Un 'break' porque el paciente solo se preocupa por la dosis más inminente, no por las de mañana
                    break; 
                }
            }
        }
        
        notificaciones.sort((n1, n2) -> {
            int prioridad = Integer.compare(
                    prioridadNotificacion((String) n1.get("tipo")),
                    prioridadNotificacion((String) n2.get("tipo")));
            if (prioridad != 0) return prioridad;
            return ((LocalDateTime) n1.get("fecha")).compareTo((LocalDateTime) n2.get("fecha"));
        });
        
        return notificaciones;
    }

    private String formatearTiempo(long minutos) {
        if (minutos < 60) {
            return minutos + (minutos == 1 ? " minuto" : " minutos");
        }

        long horas = minutos / 60;
        long minutosRestantes = minutos % 60;
        if (horas < 24) {
            return minutosRestantes == 0
                    ? horas + (horas == 1 ? " hora" : " horas")
                    : horas + (horas == 1 ? " hora y " : " horas y ")
                            + minutosRestantes + (minutosRestantes == 1 ? " minuto" : " minutos");
        }

        long dias = horas / 24;
        long horasRestantes = horas % 24;
        return horasRestantes == 0
                ? dias + (dias == 1 ? " día" : " días")
                : dias + (dias == 1 ? " día y " : " días y ")
                        + horasRestantes + (horasRestantes == 1 ? " hora" : " horas");
    }

    private int prioridadNotificacion(String tipo) {
        return switch (tipo) {
            case "AGOTADO", "DOSIS_ATRASADA" -> 0;
            case "ALERTA_STOCK" -> 1;
            case "DOSIS_PROXIMA" -> 2;
            default -> 3;
        };
    }

    double calcularCoberturaEnDias(TratamientoSmartCare tratamiento) {
        int stock = tratamiento.getStockActual();
        int cantidadPorToma = tratamiento.getCantidadPorToma();
        int frecuenciaHoras = tratamiento.getFrecuenciaHoras();
        if (stock <= 0) {
            return 0.0;
        }
        if (cantidadPorToma <= 0) {
            return Double.POSITIVE_INFINITY;
        }

        double tomasPorDia = 24.0 / (frecuenciaHoras > 0 ? frecuenciaHoras : 24);
        double consumoDiario = tomasPorDia * cantidadPorToma;
        return stock / consumoDiario;
    }

    private ResumenStockBotiquin calcularResumenStock(int idUsuario, Producto producto) {
        int envasesComprados = aEntero(detalleVentaRepository.sumCantidadByUsuarioAndProducto(
                idUsuario, producto.getIdProducto()));
        if (!tienePresentacionValida(producto)) {
            return new ResumenStockBotiquin(envasesComprados, 0, 0, 0, false);
        }

        int cantidadComprada = Math.multiplyExact(envasesComprados, producto.getContenidoEnvase());
        int cantidadConsumida = 0;
        int cantidadReservada = 0;
        for (TratamientoSmartCare tratamiento :
                smartCareRepository.findByIdUsuarioAndIdProducto(idUsuario, producto.getIdProducto())) {
            int cantidadPorToma = convertirCantidad(
                    tratamiento.getCantidadPorToma(),
                    tratamiento.getUnidadMedida(),
                    producto.getUnidadContenido());
            long tomasConfirmadas = tomaTratamientoRepository.countByIdTratamientoAndEstado(
                    tratamiento.getIdTratamiento(), "TOMADO");
            cantidadConsumida = Math.addExact(cantidadConsumida,
                    Math.multiplyExact((int) tomasConfirmadas, cantidadPorToma));

            if ("ACTIVO".equals(tratamiento.getEstado())) {
                cantidadReservada = Math.addExact(cantidadReservada, convertirCantidad(
                        tratamiento.getStockActual(),
                        tratamiento.getUnidadMedida(),
                        producto.getUnidadContenido()));
            }
        }

        int stockLibre = Math.max(0, cantidadComprada - cantidadConsumida - cantidadReservada);
        return new ResumenStockBotiquin(
                envasesComprados, cantidadConsumida, cantidadReservada, stockLibre, true);
    }

    private Producto obtenerProductoConPresentacion(int idProducto) {
        Producto producto = productoRepository.findById(idProducto)
                .orElseThrow(() -> new IllegalArgumentException("El producto vinculado ya no existe en el catálogo."));
        if (!tienePresentacionValida(producto)) {
            throw new IllegalArgumentException("Configura el contenido, la unidad y el tipo de envase del producto en el catálogo.");
        }
        return producto;
    }

    private boolean tienePresentacionValida(Producto producto) {
        return producto.getContenidoEnvase() != null
                && producto.getContenidoEnvase() > 0
                && producto.getUnidadContenido() != null
                && !producto.getUnidadContenido().isBlank()
                && producto.getTipoEnvase() != null
                && !producto.getTipoEnvase().isBlank();
    }

    private int convertirCantidad(int cantidad, String unidadOrigen, String unidadDestino) {
        String origen = normalizarUnidad(unidadOrigen);
        String destino = normalizarUnidad(unidadDestino);
        if (origen.equals(destino)) {
            return cantidad;
        }
        if ("cucharada".equals(origen) && "ml".equals(destino)) {
            return Math.multiplyExact(cantidad, 15);
        }
        if ("ml".equals(origen) && "cucharada".equals(destino)) {
            if (cantidad % 15 != 0) {
                throw new IllegalArgumentException(
                        "El contenido del envase debe ser múltiplo de 15 ml para registrarlo en cucharadas; usa mililitros para evitar perder stock.");
            }
            return cantidad / 15;
        }
        throw new IllegalArgumentException("La unidad de la pauta no coincide con la presentación del producto.");
    }

    private void validarCompatibilidadPresentacion(String unidadTratamiento, Producto producto) {
        convertirCantidad(producto.getContenidoEnvase(), producto.getUnidadContenido(), unidadTratamiento);
    }

    private String normalizarUnidad(String unidad) {
        String normalizada = Normalizer.normalize(unidad == null ? "" : unidad.trim().toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return switch (normalizada) {
            case "tabletas", "pastilla", "pastillas" -> "tableta";
            case "capsulas" -> "capsula";
            case "cucharadas" -> "cucharada";
            default -> normalizada;
        };
    }

    private String formatearCantidad(int cantidad, String unidad) {
        String normalizada = normalizarUnidad(unidad);
        String singular = switch (normalizada) {
            case "ml" -> "ml";
            case "tableta" -> "tableta";
            case "capsula" -> "cápsula";
            case "cucharada" -> "cucharada";
            case "unidad" -> "unidad";
            default -> unidad;
        };
        String plural = switch (normalizada) {
            case "ml" -> "ml";
            case "tableta" -> "tabletas";
            case "capsula" -> "cápsulas";
            case "cucharada" -> "cucharadas";
            case "unidad" -> "unidades";
            default -> unidad + "s";
        };
        return cantidad + " " + (cantidad == 1 ? singular : plural);
    }

    private record ResumenStockBotiquin(
            int envasesComprados,
            int cantidadConsumida,
            int cantidadReservada,
            int stockLibre,
            boolean presentacionConfigurada
    ) {}

    private void validarPautaParaRegistro(TratamientoSmartCare tratamiento) {
        if (tratamiento == null) {
            throw new IllegalArgumentException("Los datos del tratamiento son obligatorios.");
        }
        if (tratamiento.getCantidadInicial() <= 0
                || tratamiento.getCantidadPorToma() <= 0
                || tratamiento.getCantidadInicial() < tratamiento.getCantidadPorToma()) {
            throw new IllegalArgumentException(
                    "La cantidad inicial debe permitir al menos una toma completa.");
        }
        validarFrecuencia(tratamiento.getFrecuenciaHoras());
        if (tratamiento.getFechaInicio() == null) {
            throw new IllegalArgumentException("La fecha de inicio es obligatoria.");
        }
        validarHoraPrimeraDosis(tratamiento.getHoraPrimeraDosis());
    }

    private void validarPautaParaActualizacion(TratamientoSmartCare datosNuevos) {
        if (datosNuevos == null) {
            throw new IllegalArgumentException("Los datos de la pauta son obligatorios.");
        }
        if (datosNuevos.getCantidadPorToma() <= 0) {
            throw new IllegalArgumentException("La cantidad por toma debe ser mayor que cero.");
        }
        validarFrecuencia(datosNuevos.getFrecuenciaHoras());
    }

    private void validarFrecuencia(int frecuenciaHoras) {
        if (frecuenciaHoras <= 0) {
            throw new IllegalArgumentException("La frecuencia debe ser mayor que cero horas.");
        }
    }

    private void validarHoraPrimeraDosis(String horaPrimeraDosis) {
        if (horaPrimeraDosis == null || horaPrimeraDosis.isBlank()) {
            throw new IllegalArgumentException("La hora de la primera dosis es obligatoria.");
        }
        try {
            LocalTime.parse(horaPrimeraDosis);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("La hora de la primera dosis debe tener formato HH:mm.", exception);
        }
    }
    
}