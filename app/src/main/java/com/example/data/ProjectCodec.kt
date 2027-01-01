package com.example.data

import com.example.model.AspectRatioPreset
import com.example.model.DEFAULT_NIGHT_RADIO_URI
import com.example.model.ExportConfig
import com.example.model.SonoraProject
import com.example.model.TemplatePreset
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

data class SonoraBundleEnvelope(
    val format: String = "sonora_bundle",
    val version: Int = 2,
    val kind: String = "project", // "project" or "template"
    val name: String? = null,
    val subtitle: String? = null,
    val category: String? = null,
    val project: SonoraProject? = null,
)

sealed class ImportedBundleResult {
    data class ProjectImported(
        val project: SonoraProject,
        val hadExternalUriNotice: Boolean,
    ) : ImportedBundleResult()

    data class TemplateImported(
        val template: TemplatePreset,
        val hadExternalUriNotice: Boolean,
    ) : ImportedBundleResult()

    data class Invalid(val reason: String) : ImportedBundleResult()
}

object ProjectCodec {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(SonoraProject::class.java).indent("  ")
    private val bundleAdapter = moshi.adapter(SonoraBundleEnvelope::class.java).indent("  ")
    private val exportConfigAdapter = moshi.adapter(ExportConfig::class.java)

    fun encode(project: SonoraProject): String = adapter.toJson(project)

    fun decode(json: String): SonoraProject? = runCatching {
        adapter.fromJson(json)
    }.getOrNull()

    fun encodeProjectBundle(project: SonoraProject): String =
        bundleAdapter.toJson(
            SonoraBundleEnvelope(
                format = "sonora_bundle",
                version = 2,
                kind = "project",
                name = project.name,
                subtitle = "${project.aspectRatio.label} • ${project.spectrumLayers.firstOrNull()?.type?.label ?: "Spectrum"}",
                project = project,
            ),
        )

    fun encodeTemplateBundle(template: TemplatePreset, category: String = "Custom"): String {
        val proj = decode(template.projectJson) ?: SonoraProject(name = template.name)
        return bundleAdapter.toJson(
            SonoraBundleEnvelope(
                format = "sonora_bundle",
                version = 2,
                kind = "template",
                name = template.name,
                subtitle = template.subtitle,
                category = category,
                project = proj,
            ),
        )
    }

    /**
     * Safely decodes either a versioned [SonoraBundleEnvelope] (.sonora.json / .sntpl.json)
     * or a legacy raw [SonoraProject] JSON file, assigning fresh IDs and normalizing external URIs.
     */
    fun decodeImportBundle(rawJson: String): ImportedBundleResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return ImportedBundleResult.Invalid("File is not valid Sonora JSON")
        }

        val envelope = runCatching { bundleAdapter.fromJson(trimmed) }.getOrNull()
        if (envelope?.project != null && envelope.format == "sonora_bundle") {
            val (cleanProject, hadExternal) = sanitizeImportedProject(envelope.project)
            return if (envelope.kind.equals("template", ignoreCase = true)) {
                val name = envelope.name?.takeIf { it.isNotBlank() } ?: cleanProject.name
                val subtitle = envelope.subtitle?.takeIf { it.isNotBlank() }
                    ?: "${cleanProject.aspectRatio.label} • ${cleanProject.spectrumLayers.firstOrNull()?.type?.label ?: "Spectrum"}"
                ImportedBundleResult.TemplateImported(
                    template = TemplatePreset(
                        id = "custom-${UUID.randomUUID()}",
                        name = name,
                        subtitle = subtitle,
                        aspectRatio = cleanProject.aspectRatio,
                        previewAssetId = cleanProject.media.backgroundAssetId,
                        projectJson = encode(cleanProject),
                    ),
                    hadExternalUriNotice = hadExternal,
                )
            } else {
                ImportedBundleResult.ProjectImported(
                    project = cleanProject.copy(
                        name = envelope.name?.takeIf { it.isNotBlank() } ?: cleanProject.name,
                    ),
                    hadExternalUriNotice = hadExternal,
                )
            }
        }

        val legacyProject = decode(trimmed)
        if (legacyProject != null && legacyProject.spectrumLayers.isNotEmpty()) {
            val (cleanProject, hadExternal) = sanitizeImportedProject(legacyProject)
            return ImportedBundleResult.ProjectImported(
                project = cleanProject,
                hadExternalUriNotice = hadExternal,
            )
        }

        return ImportedBundleResult.Invalid("Unsupported or corrupted .sonora / .sntpl file")
    }

    private fun sanitizeImportedProject(source: SonoraProject): Pair<SonoraProject, Boolean> {
        val now = System.currentTimeMillis()
        val hasExternalBg = source.media.customBackgroundUri?.startsWith("content://") == true ||
            source.media.customBackgroundUri?.startsWith("file://") == true
        val hasExternalCover = source.media.customCoverUri?.startsWith("content://") == true ||
            source.media.customCoverUri?.startsWith("file://") == true
        val hasExternalAudio = source.audio.audioUri != null && source.audio.audioUri != DEFAULT_NIGHT_RADIO_URI
        val hadExternal = hasExternalBg || hasExternalCover || hasExternalAudio

        val safeAudio = if (hasExternalAudio) {
            source.audio.copy(
                audioUri = DEFAULT_NIGHT_RADIO_URI,
                audioFileName = "Night Radio.mp3 (fallback)",
            )
        } else source.audio

        val safeMedia = source.media.copy(
            customBackgroundUri = if (hasExternalBg) null else source.media.customBackgroundUri,
            customCoverUri = if (hasExternalCover) null else source.media.customCoverUri,
        )

        val cleaned = source.copy(
            id = UUID.randomUUID().toString(),
            name = source.name.ifBlank { "Imported Session" },
            createdAt = now,
            updatedAt = now,
            media = safeMedia,
            audio = safeAudio,
            aspectRatio = source.aspectRatio ?: AspectRatioPreset.RATIO_16_9,
        )
        return cleaned to hadExternal
    }

    fun encodeExportConfig(config: ExportConfig): String = exportConfigAdapter.toJson(config)

    fun decodeExportConfig(json: String): ExportConfig? = runCatching {
        exportConfigAdapter.fromJson(json)
    }.getOrNull()
}
