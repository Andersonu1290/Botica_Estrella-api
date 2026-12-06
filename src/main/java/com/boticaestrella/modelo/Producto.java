package com.boticaestrella.modelo;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "productos")
public class Producto {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_producto")
    private int idProducto;

    @Column(name = "codigo_SKU")
    private String codigoSKU;

    @Column(name = "nombre")
    private String nombre;

    @Column(name = "id_categoria")
    private int idCategoria;

    @Column(name = "stock_actual")
    private int stockActual;

    @Column(name = "stock_minimo")
    private int stockMinimo;

    @Column(name = "contenido_envase")
    private Integer contenidoEnvase;

    @Column(name = "unidad_contenido", length = 20)
    private String unidadContenido;

    @Column(name = "tipo_envase", length = 20)
    private String tipoEnvase;

    @Column(name = "precio", columnDefinition = "DECIMAL(10,2)")
    private double precio;

    @Lob
    @JsonIgnore // 🔥 Se queda para que el JSON vuele de rápido
    @Column(name = "imagen", columnDefinition = "MEDIUMBLOB")
    private byte[] imagen;

    public Producto() {}

    public int getIdProducto() { return idProducto; }
    public void setIdProducto(int idProducto) { this.idProducto = idProducto; }

    public String getCodigoSKU() { return codigoSKU; }
    public void setCodigoSKU(String codigoSKU) { this.codigoSKU = codigoSKU; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public int getIdCategoria() { return idCategoria; }
    public void setIdCategoria(int idCategoria) { this.idCategoria = idCategoria; }

    public int getStockActual() { return stockActual; }
    public void setStockActual(int stockActual) { this.stockActual = stockActual; }

    public int getStockMinimo() { return stockMinimo; }
    public void setStockMinimo(int stockMinimo) { this.stockMinimo = stockMinimo; }

    public Integer getContenidoEnvase() { return contenidoEnvase; }
    public void setContenidoEnvase(Integer contenidoEnvase) { this.contenidoEnvase = contenidoEnvase; }

    public String getUnidadContenido() { return unidadContenido; }
    public void setUnidadContenido(String unidadContenido) { this.unidadContenido = unidadContenido; }

    public String getTipoEnvase() { return tipoEnvase; }
    public void setTipoEnvase(String tipoEnvase) { this.tipoEnvase = tipoEnvase; }

    public double getPrecio() { return precio; }
    public void setPrecio(double precio) { this.precio = precio; }
    
    public byte[] getImagen() { return imagen; }
    public void setImagen(byte[] imagen) { this.imagen = imagen; }
}