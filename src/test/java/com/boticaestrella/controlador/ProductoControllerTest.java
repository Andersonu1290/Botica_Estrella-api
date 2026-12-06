package com.boticaestrella.controlador;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;

import com.boticaestrella.modelo.Producto;
import com.boticaestrella.servicio.ServicioProducto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
public class ProductoControllerTest {

    @Mock
    private ServicioProducto servicioProducto;

    @InjectMocks
    private ProductoController productoController;

    @Test
    void listarProductos_returnsList() {
        when(servicioProducto.obtenerInventarioActivo()).thenReturn(List.of(new Producto()));
        ResponseEntity<List<Producto>> resp = productoController.listarProductos();
        assertEquals(200, resp.getStatusCode().value());
        assertEquals(1, resp.getBody().size());
    }

    @Test
    void buscarPorId_notFound() {
        when(servicioProducto.buscarProducto(5)).thenReturn(null);
        ResponseEntity<?> resp = productoController.buscarPorId(5);
        assertEquals(404, resp.getStatusCode().value());
    }

    @Test
    void buscarPorId_found() {
        Producto p = new Producto();
        p.setIdProducto(3);
        when(servicioProducto.buscarProducto(3)).thenReturn(p);
        ResponseEntity<?> resp = productoController.buscarPorId(3);
        assertEquals(200, resp.getStatusCode().value());
        Producto body = (Producto) resp.getBody();
        assertEquals(3, body.getIdProducto());
    }

    @Test
    void eliminarProducto_returnsNotFound_whenServiceReturnsFalse() {
        when(servicioProducto.eliminarProducto(9)).thenReturn(false);
        ResponseEntity<?> resp = productoController.eliminarProducto(9);
        assertEquals(404, resp.getStatusCode().value());
    }

    @Test
    void guardarProducto_persisteLaPresentacionDeVenta() {
        ResponseEntity<?> respuesta = productoController.guardarProducto(
                0, "AMB-120", "Ambroxol jarabe", 2, 10, 2, 12.5,
                120, "ml", "frasco", null);

        assertEquals(201, respuesta.getStatusCode().value());
        ArgumentCaptor<Producto> producto = ArgumentCaptor.forClass(Producto.class);
        verify(servicioProducto).guardarProducto(producto.capture());
        assertEquals(120, producto.getValue().getContenidoEnvase());
        assertEquals("ml", producto.getValue().getUnidadContenido());
        assertEquals("frasco", producto.getValue().getTipoEnvase());
    }

    @Test
    void guardarProducto_rechazaPresentacionIncompleta() {
        ResponseEntity<?> respuesta = productoController.guardarProducto(
                0, "AMB-120", "Ambroxol jarabe", 2, 10, 2, 12.5,
                120, "ml", null, null);

        assertEquals(400, respuesta.getStatusCode().value());
        verify(servicioProducto, never()).guardarProducto(any());
    }
}

