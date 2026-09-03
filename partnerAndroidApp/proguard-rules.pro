# Serialization models are referenced by generated serializers.
-keepattributes *Annotation*

# Ktor uses the SLF4J API, while Android routes logging through its own
# backend. The optional JVM StaticLoggerBinder is intentionally absent.
-dontwarn org.slf4j.impl.StaticLoggerBinder
