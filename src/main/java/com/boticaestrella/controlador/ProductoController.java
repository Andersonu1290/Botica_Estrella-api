package com.boticaestrella.controlador;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.dao.DataIntegrityViolationException;

import com.boticaestrella.modelo.Producto;
import com.boticaestrella.servicio.ServicioProducto;
@RestController
@RequestMapping("/api/v1/productos")
@CrossOrigin(origins = "*") // Permite la conexión segura con cualquier frontend
public class ProductoController {

    private final ServicioProducto servicioProducto;

    // Inyección de dependencias por constructor
    public ProductoController(ServicioProducto servicioProducto) {
        this.servicioProducto = servicioProducto;
    }

    /**
     * Endpoint: GET /api/v1/productos
     * Reemplaza por completo el bloque "listar" de tu antiguo Servlet.
     */
    @GetMapping
    public ResponseEntity<List<Producto>> listarProductos() {
        List<Producto> productos = servicioProducto.obtenerInventarioActivo();
        return ResponseEntity.ok(productos);
    }

    /**
     * Endpoint: GET /api/v1/productos/{id}
     * Reemplaza por completo la lógica previa a la renderización del formulario "editar".
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable int id) {
        Producto producto = servicioProducto.buscarProducto(id);
        if (producto != null) {
            return ResponseEntity.ok(producto);
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "El producto con ID " + id + " no fue encontrado."));
    }

    /**
     * Endpoint: POST /api/v1/productos
     * Reemplaza por completo la lógica "guardar" del doPost para inserciones y actualizaciones.
     * Al usar consume MULTIPART_FORM_DATA_VALUE se permite recibir los textos de los campos y la imagen a la vez.
     */

    @GetMapping("/{id}/imagen")
    public ResponseEntity<byte[]> obtenerImagen(@PathVariable int id) {
    
        Producto producto = servicioProducto.buscarProducto(id);
    
        if (producto == null || producto.getImagen() == null) {
            return ResponseEntity.notFound().build();
        }
    
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .body(producto.getImagen());
    }


    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> guardarProducto(
            @RequestParam(value = "idProducto", defaultValue = "0") int idProducto,
            @RequestParam("codigoSKU") String codigoSKU,
            @RequestParam("nombre") String nombre,
            @RequestParam("idCategoria") int idCategoria,
            @RequestParam("stockActual") int stockActual,
            @RequestParam("stockMinimo") int stockMinimo,
            @RequestParam("precio") double precio,
            @RequestParam(value = "contenidoEnvase", required = false) Integer contenidoEnvase,
            @RequestParam(value = "unidadContenido", required = false) String unidadContenido,
            @RequestParam(value = "tipoEnvase", required = false) String tipoEnvase,
            @RequestPart(value = "imagen", required = false) MultipartFile imagenFile) {

        try {
            boolean presentacionVacia = contenidoEnvase == null
                    && (unidadContenido == null || unidadContenido.isBlank())
                    && (tipoEnvase == null || tipoEnvase.isBlank());
            boolean presentacionCompleta = contenidoEnvase != null
                    && contenidoEnvase > 0
                    && unidadContenido != null && !unidadContenido.isBlank()
                    && tipoEnvase != null && !tipoEnvase.isBlank();
            if (!presentacionVacia && !presentacionCompleta) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Completa una presentación válida: contenido, unidad y tipo de envase."));
            }
            if (unidadContenido != null && !List.of("ml", "tableta", "capsula", "unidad")
                    .contains(unidadContenido.trim().toLowerCase(Locale.ROOT))) {
                return ResponseEntity.badRequest().body(Map.of("error", "La unidad de contenido no es válida."));
            }
            if (tipoEnvase != null && !List.of("frasco", "caja", "paquete", "unidad")
                    .contains(tipoEnvase.trim().toLowerCase(Locale.ROOT))) {
                return ResponseEntity.badRequest().body(Map.of("error", "El tipo de envase no es válido."));
            }

            Producto producto = new Producto();
            producto.setIdProducto(idProducto);
            producto.setCodigoSKU(codigoSKU);
            producto.setNombre(nombre);
            producto.setIdCategoria(idCategoria);
            producto.setStockActual(stockActual);
            producto.setStockMinimo(stockMinimo);
            producto.setContenidoEnvase(contenidoEnvase);
            producto.setUnidadContenido(unidadContenido == null ? null : unidadContenido.trim().toLowerCase(Locale.ROOT));
            producto.setTipoEnvase(tipoEnvase == null ? null : tipoEnvase.trim().toLowerCase(Locale.ROOT));
            producto.setPrecio(precio);

            // Si el cliente adjuntó una imagen, extraemos sus bytes de forma nativa con Spring
            if (imagenFile != null && !imagenFile.isEmpty()) {
                producto.setImagen(imagenFile.getBytes());
            } else if (idProducto != 0) {
                // Si estamos editando y no enviaron imagen nueva, recuperamos la imagen anterior para no borrarla
                Producto prodExistente = servicioProducto.buscarProducto(idProducto);
                if (prodExistente != null) {
                    producto.setImagen(prodExistente.getImagen());
                }
            }

            // Ejecutamos tu servicio transaccional que gestiona el inventario y las series en cascada
            servicioProducto.guardarProducto(producto);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("mensaje", "Producto procesado y guardado correctamente en la botica."));

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Error al guardar el producto: " + e.getMessage()));
        }
    }

    /**
     * Endpoint: DELETE /api/v1/productos/{id}
     * Reemplaza por completo el bloque "eliminar" de tu antiguo Servlet.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminarProducto(@PathVariable int id) {
        try {
            boolean eliminado = servicioProducto.eliminarProducto(id);
            if (eliminado) {
                return ResponseEntity.ok(Map.of("mensaje", "Producto eliminado correctamente de los registros."));
            }
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "No se pudo eliminar. El producto no existe."));
                    
        } catch (DataIntegrityViolationException e) {
            // Atrapamos específicamente el bloqueo por Llaves Foráneas de la BD
            return ResponseEntity.status(HttpStatus.CONFLICT) // Retorna un HTTP 409
                    .body(Map.of("error", "No se puede eliminar: El producto tiene stock y series vinculadas en el inventario."));
        } catch (Exception e) {
            // Cualquier otro error general
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error interno al intentar eliminar el producto."));
        }
    }

}
