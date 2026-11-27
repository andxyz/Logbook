package com.andxyz.logbook.logging

import ch.qos.logback.classic.spi.ILoggingEvent
import com.andxyz.logbook.config.KtorEnv
import net.logstash.logback.composite.GlobalCustomFieldsJsonProvider
import net.logstash.logback.decorate.PrettyPrintingDecorator
import net.logstash.logback.encoder.LogstashEncoder
import tools.jackson.databind.json.JsonMapper
import java.io.OutputStream

class JsonConsoleEncoder : LogstashEncoder() {
    private var colorize = false

    override fun start() {
        val environment = runCatching { KtorEnv.current }.getOrDefault(KtorEnv.PRODUCTION)
        colorize = environment == KtorEnv.DEVELOPMENT
        addProvider(GlobalCustomFieldsJsonProvider<ILoggingEvent>().apply {
            customFields = """{"deployment.environment.name":"${environment.id}"}"""
        })
        if (colorize) addDecorator(PrettyPrintingDecorator<JsonMapper, JsonMapper.Builder>())
        super.start()
    }

    override fun encode(event: ILoggingEvent): ByteArray {
        val json = super.encode(event)
        if (!colorize) return json
        return JsonColorizer.colorize(json.toString(Charsets.UTF_8), event.level).toByteArray(Charsets.UTF_8)
    }

    override fun encode(event: ILoggingEvent, outputStream: OutputStream) {
        if (colorize) outputStream.write(encode(event)) else super.encode(event, outputStream)
    }
}
