# Room y DataStore incluyen sus propias reglas de consumidor.
# Se conservan los nombres de las entidades para los esquemas de Room.
-keep class pe.yapevoice.business.data.db.** { *; }
# El servicio de notificaciones se referencia desde el AndroidManifest.
-keep class pe.yapevoice.business.service.PaymentNotificationListener { *; }
