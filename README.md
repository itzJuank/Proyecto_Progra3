# SIFAC · Entrega 2

Sistema de facturación para ferretería. Desde la caja puedes consultar clientes, vender en colones o dólares, revisar el inventario y hacer el cierre del día.

## Cómo iniciar el programa

Abre en **Apache NetBeans 31** la carpeta que contiene `build.xml`. Selecciona **JDK 26** y ejecuta **Clean and Build**. También puedes compilar desde una terminal con `ant clean jar`.

En NetBeans, elige **Run Project** para abrir la caja. Si quieres abrir dos cajas desde la terminal, usa nombres distintos.

```sh
java -jar dist/SIFAC_Entrega1.jar caja-1
java -jar dist/SIFAC_Entrega1.jar caja-2
```

## Prueba rápida

1. Ingresa `13` como porcentaje de impuesto de prueba.
2. En **Nuevo documento**, consulta la cédula ficticia `112340567` y selecciona **Factura de contado**.
3. Elige colones, agrega una unidad de `P001` y pulsa **Emitir**.
4. Abre **Confirmados de hoy por monto** para ver el número de factura. Consulta el inventario o el cierre desde el menú.

Para probar dólares, elige **USD** al crear el documento. SIFAC consulta la tasa de venta del Banco Central. Si un envío queda pendiente, usa **Reintentar envío** cuando vuelva el servidor.
