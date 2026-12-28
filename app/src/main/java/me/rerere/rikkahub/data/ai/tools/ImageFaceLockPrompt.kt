/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import me.rerere.rikkahub.data.datastore.ImagePersonaReference
import me.rerere.rikkahub.data.datastore.Settings
import java.io.File
import kotlin.uuid.Uuid

internal data class ImagePersonaSlot(
    val roleKey: String,
    val displayName: String,
    val shortLabel: String,
    val isUser: Boolean,
    val isCurrentAssistant: Boolean,
    val assistantIndex: Int?,
    val storedImagePaths: List<String>,
    val appearanceNote: String,
)

internal data class ResolvedFaceLockSlot(
    val slot: ImagePersonaSlot,
    val files: List<File>,
)

internal data class ResolvedFaceLockSelection(
    val resolvedSlots: List<ResolvedFaceLockSlot>,
    val unresolvedRoles: List<String>,
    val allImageFiles: List<File>,
) {
    val usedRoleLabels: List<String>
        get() = resolvedSlots.map { it.slot.shortLabel }
}

internal object ImageFaceLockPrompt {
    const val MAX_FACE_LOCK_REFERENCE_IMAGES = 6

    fun listPersonaSlots(
        settings: Settings,
        currentAssistantId: Uuid? = null,
    ): List<ImagePersonaSlot> {
        val refMap = settings.imageGenerationPersonaRefs.associateBy { it.roleKey }
        val userNick = settings.displaySetting.userNickname.trim()
        val userRef = refMap[ImagePersonaReference.USER_ROLE_KEY]
        val userSlot = ImagePersonaSlot(
            roleKey = ImagePersonaReference.USER_ROLE_KEY,
            displayName = if (userNick.isNotEmpty()) "用户 · $userNick" else "用户",
            shortLabel = userNick.ifEmpty { "用户" },
            isUser = true,
            isCurrentAssistant = false,
            assistantIndex = null,
            storedImagePaths = userRef?.imagePaths.orEmpty(),
            appearanceNote = userRef?.appearanceNote.orEmpty().trim(),
        )

        val assistantSlots = settings.assistants.mapIndexed { index, assistant ->
            val roleKey = ImagePersonaReference.assistantRoleKey(assistant.id)
            val ref = refMap[roleKey]
            val number = index + 1
            val trimmedName = assistant.name.trim()
            val shortLabel = trimmedName.ifEmpty { "助手$number" }
            val displayName = if (trimmedName.isNotEmpty()) {
                "助手$number · $trimmedName"
            } else {
                "助手$number"
            }
            ImagePersonaSlot(
                roleKey = roleKey,
                displayName = displayName,
                shortLabel = shortLabel,
                isUser = false,
                isCurrentAssistant = currentAssistantId != null && assistant.id == currentAssistantId,
                assistantIndex = number,
                storedImagePaths = ref?.imagePaths.orEmpty(),
                appearanceNote = ref?.appearanceNote.orEmpty().trim(),
            )
        }

        return listOf(userSlot) + assistantSlots
    }

    fun resolveRoleSlot(
        rawArg: String,
        slots: List<ImagePersonaSlot>,
    ): ImagePersonaSlot? {
        val trimmed = rawArg.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()

        // 1. Exact roleKey match (user / assistant:<uuid>)
        slots.firstOrNull { it.roleKey.equals(trimmed, ignoreCase = true) }?.let { return it }

        // 2. User aliases
        if (lower in USER_ALIASES) {
            return slots.firstOrNull { it.isUser }
        }

        // 3. Current assistant aliases
        if (lower in CURRENT_ASSISTANT_ALIASES) {
            return slots.firstOrNull { it.isCurrentAssistant }
                ?: slots.filterNot { it.isUser }.singleOrNull()
        }

        // 4. Numbered assistant aliases (助手1, assistant1, assistant_1, assistant 1)
        val numberedMatch = NUMBERED_ASSISTANT_REGEX.matchEntire(lower)
        if (numberedMatch != null) {
            val idx = numberedMatch.groupValues[1].toIntOrNull()
            if (idx != null) {
                slots.firstOrNull { it.assistantIndex == idx }?.let { return it }
            }
        }

        // 5. Display name / short label exact match (prefer current assistant on name collision)
        val nameMatches = slots.filter {
            it.shortLabel.equals(trimmed, ignoreCase = true) ||
                it.displayName.equals(trimmed, ignoreCase = true)
        }
        return nameMatches.firstOrNull { it.isCurrentAssistant } ?: nameMatches.firstOrNull()
    }

    fun resolveSelection(
        requestedRoles: List<String>,
        slots: List<ImagePersonaSlot>,
        resolveFile: (String) -> File?,
        maxTotalImages: Int = MAX_FACE_LOCK_REFERENCE_IMAGES,
    ): ResolvedFaceLockSelection {
        val resolvedSlots = mutableListOf<ResolvedFaceLockSlot>()
        val unresolvedRoles = mutableListOf<String>()
        val seenRoleKeys = mutableSetOf<String>()
        val seenCanonicalPaths = mutableSetOf<String>()
        val allFiles = mutableListOf<File>()

        requestedRoles.forEach { rawRole ->
            val trimmed = rawRole.trim()
            if (trimmed.isEmpty()) return@forEach
            val slot = resolveRoleSlot(trimmed, slots)
            if (slot == null) {
                unresolvedRoles.add(trimmed)
                return@forEach
            }
            if (!seenRoleKeys.add(slot.roleKey)) return@forEach

            val slotFiles = mutableListOf<File>()
            for (storedPath in slot.storedImagePaths) {
                if (allFiles.size >= maxTotalImages) break
                val file = resolveFile(storedPath) ?: continue
                val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                if (seenCanonicalPaths.add(canonical)) {
                    slotFiles.add(file)
                    allFiles.add(file)
                }
            }
            if (slotFiles.isEmpty()) {
                unresolvedRoles.add(slot.displayName)
            } else {
                resolvedSlots.add(ResolvedFaceLockSlot(slot = slot, files = slotFiles))
            }
        }

        return ResolvedFaceLockSelection(
            resolvedSlots = resolvedSlots,
            unresolvedRoles = unresolvedRoles,
            allImageFiles = allFiles,
        )
    }

    fun buildFaceLockPrompt(
        userPrompt: String,
        resolvedSlots: List<ResolvedFaceLockSlot>,
        extraReferenceCount: Int = 0,
    ): String {
        val cleanPrompt = userPrompt.trim()
        if (resolvedSlots.isEmpty()) return cleanPrompt

        var imageIndex = 1
        val lines = buildList {
            add("[Character Identity & Face Lock Instructions]")
            add(
                "Strictly preserve the facial features, hairstyle, hair color, eye color, and distinctive visual appearance " +
                    "of the following character(s) from the attached reference image(s):"
            )
            resolvedSlots.forEach { resolved ->
                val indices = (imageIndex until (imageIndex + resolved.files.size)).map { "#$it" }
                imageIndex += resolved.files.size
                val roleKind = if (resolved.slot.isUser) "user" else "assistant"
                val refLabel = if (indices.size == 1) {
                    "Reference image ${indices.first()}"
                } else {
                    "Reference images ${indices.joinToString(", ")}"
                }
                val noteSuffix = resolved.slot.appearanceNote
                    .takeIf { it.isNotBlank() }
                    ?.let { " Appearance notes: $it." }
                    .orEmpty()
                add("- Character \"${resolved.slot.shortLabel}\" ($roleKind): match $refLabel.$noteSuffix")
            }
            if (extraReferenceCount > 0) {
                val extraIndices = (imageIndex until (imageIndex + extraReferenceCount)).map { "#$it" }
                add(
                    "- Additional scene/style/composition reference(s): " +
                        "${if (extraIndices.size == 1) "Reference image" else "Reference images"} ${extraIndices.joinToString(", ")}."
                )
            }
            add(
                "Keep each character's face and identity consistent with their assigned reference image(s), " +
                    "while naturally adapting pose, expression, outfit, lighting, and setting to the prompt below."
            )
            add("")
            add("[Scene / Generation Prompt]")
            add(cleanPrompt)
        }
        return lines.joinToString("\n")
    }

    private val USER_ALIASES = setOf(
        "user", "用户", "me", "主人", "玩家", "用户本人", "self_user"
    )

    private val CURRENT_ASSISTANT_ALIASES = setOf(
        "self", "current_assistant", "assistant", "me_assistant", "自己", "当前助手", "助手本人"
    )

    private val NUMBERED_ASSISTANT_REGEX = Regex("^(?:助手|assistant)[\\s_-]*(\\d+)$")
}
