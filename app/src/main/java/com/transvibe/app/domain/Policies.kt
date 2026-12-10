package com.transvibe.app.domain

object MemoryBudgetPolicy {
    const val DEFAULT_CHANNEL_CAPACITY = 2
    const val MAX_QUEUED_PCM_BYTES = 8 * 1024 * 1024 // 8 MiB hard bound
    const val HIGH_MEMORY_MODEL_THRESHOLD_MB = 4096
}

object CacheInvalidationPolicy {
    fun isTranscriptCacheValid(
        cached: SessionSnapshot,
        currentMediaFingerprint: String,
        currentTrackIndex: Int,
        currentModelId: String,
        currentModelSha256: String?,
        currentSourceLang: String,
        currentPreprocessingVersion: Int,
        currentProfileVersion: Int
    ): Boolean {
        return cached.mediaContentFingerprint == currentMediaFingerprint &&
            cached.selectedAudioTrackIndex == currentTrackIndex &&
            cached.actualModelId == currentModelId &&
            cached.modelSha256 == currentModelSha256 &&
            cached.sourceLanguageSetting == currentSourceLang &&
            cached.preprocessingVersion == currentPreprocessingVersion &&
            cached.profileVersion == currentProfileVersion
    }
}

object RoutingPolicy {
    // A single-language recognizer labels its output with its fixed language;
    // it does not detect the actual spoken language. Require an explicit choice
    // for new Moonshine jobs, while keeping legacy recovery compatible.
    fun resolveNewJobLanguageCompatibility(model: ModelDefinition, requestedSourceLang: String, targetLang: String): Result<Unit> {
        if ((model.engineType == EngineType.SHERPA_MOONSHINE_AR || model.engineType == EngineType.SHERPA_MOONSHINE_EN) &&
            requestedSourceLang == "auto") {
            return Result.failure(IllegalArgumentException("MOONSHINE_SOURCE_REQUIRED: Select the actual spoken language before using Moonshine."))
        }
        return resolveLanguageCompatibility(model, requestedSourceLang, targetLang)
    }

    fun resolveLanguageCompatibility(
        model: ModelDefinition,
        requestedSourceLang: String,
        targetLang: String
    ): Result<Unit> {
        if (model.arabicOnly && requestedSourceLang != "auto" && requestedSourceLang != "ar") {
            return Result.failure(
                IllegalArgumentException("${model.displayNameEn} supports Arabic speech only.")
            )
        }
        // Arabic transcript-only is valid only when the selected engine
        // actually supports Arabic input; do not bypass the allowlist.
        if (requestedSourceLang != "auto" &&
            model.supportedLanguages.isNotEmpty() &&
            !model.supportedLanguages.contains(requestedSourceLang)
        ) {
            return Result.failure(
                IllegalArgumentException("Language $requestedSourceLang is not in verified allowlist for ${model.modelId}")
            )
        }
        return Result.success(Unit)
    }
}
