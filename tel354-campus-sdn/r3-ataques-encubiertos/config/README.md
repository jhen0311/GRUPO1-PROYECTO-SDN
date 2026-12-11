# config · Parámetros de R3

`r3-netcfg.json` es la network config de M4a y M5: ventanas y umbrales de M4a, modo de M5 (ACTIVO u OBSERVACION), duración de N1 y N2, reserva por switch y criticidad de cada destino (CRÍTICO, MAYOR o MENOR). `instalar_r3.sh` la carga en el clúster; para cambiar un valor se edita aquí y se vuelve a cargar, sin recompilar. La justificación de cada umbral está en el LLSD del informe final.
