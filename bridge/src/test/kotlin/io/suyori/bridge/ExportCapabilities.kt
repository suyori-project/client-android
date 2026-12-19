package io.suyori.bridge

import io.suyori.core.DecoderProbe
import kotlinx.serialization.json.Json
import java.io.File

fun main(args: Array<String>) {
    require(args.size == 5)
    val probe = DecoderProbe(
        args[0].split(','),
        args[1].split(','),
        args[2].toInt(),
        args[3].toInt(),
        args[4].toInt(),
    )
    val output = Json { encodeDefaults = true }.encodeToString(media3Capabilities(probe))
    File("build/capabilities.json").writeText(output)
}
