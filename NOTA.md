# Nota de decisión – Andén

**Decisión:** separé la fuente de verdad del estado (`fleet`, `onlyLow`, `selectedId`, `inspected`) de lo derivado (`rows`, `detail`) y moví la validación de la ronda al Repository, antes de escribir en SQLite.
**Síntoma:** `detail` era una copia del robot y quedaba desactualizada al actualizar; `replace()` borraba toda la tabla, lo que impedía conservar el "revisado"; y la respuesta de la API se guardaba sin validar.
**Prueba 1:** ronda `invalida` + Actualizar flota → _[completar: mensaje que viste]_; la lista sigue con la última copia válida y tras cerrar y reabrir el proceso también.
**Prueba 2:** marcar AMR-03 dos veces, pasar a la ronda B, cerrar el proceso y reabrir sin red → _[completar: resultado observado]_.
