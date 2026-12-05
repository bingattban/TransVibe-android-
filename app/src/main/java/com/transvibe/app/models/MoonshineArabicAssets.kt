package com.transvibe.app.models

import java.io.File

/** Shared installer/runtime validation for the upstream Moonshine v2 merged decoder layout.
 * Legacy four-file bundles remain supported; never mix assets from different directories. */
internal object MoonshineArabicAssets {
    data class Assets(val tokens: File, val encoder: File, val merged: File?,
                      val preprocessor: File? = null, val uncached: File? = null, val cached: File? = null)

    fun resolve(root: File): Result<Assets> = runCatching {
        val files = root.walkTopDown().filter { it.isFile }.toList()
        fun one(label: String, matches: List<File>): File {
            require(matches.size == 1 && matches.single().length() > 0L) {
                "MISSING_MODEL_ASSET: Expected one nonempty " + label
            }
            return matches.single()
        }
        val tokens = one("tokens.txt", files.filter { it.name == "tokens.txt" })
        val models = files.filter { it.extension in setOf("onnx", "ort") }
        val encoder = one("Moonshine encoder", models.filter { it.name.contains("encode") })
        val merged = models.filter { it.name.contains("merged") && it.name.contains("decode") }
        val assets = if (merged.isNotEmpty()) {
            Assets(tokens, encoder, one("Moonshine merged decoder", merged))
        } else {
            Assets(tokens, encoder, null,
                one("Moonshine preprocessor", models.filter { it.name.contains("preprocess") }),
                one("Moonshine uncached decoder", models.filter { it.name.contains("uncached") }),
                one("Moonshine cached decoder", models.filter { it.name.contains("cached") && !it.name.contains("uncached") }))
        }
        require(listOfNotNull(assets.encoder, assets.merged, assets.preprocessor, assets.uncached, assets.cached)
            .all { it.parentFile == tokens.parentFile }) { "MISSING_MODEL_ASSET: Mixed Moonshine directories" }
        assets
    }
}
