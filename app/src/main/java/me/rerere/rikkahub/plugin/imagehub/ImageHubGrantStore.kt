package me.rerere.rikkahub.plugin.imagehub

import android.content.Context
import me.rerere.rikkahub.plugin.manager.PluginHostGrantStore
import java.util.UUID

enum class ImageHubGrant(val permission: String) {
    READ("imagehub.read"),
    PUBLISH("imagehub.publish"),
    IMPORT("imagehub.import"),
}

class ImageHubGrantStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PluginHostGrantStore.IMAGE_HUB_GRANTS_PREFERENCES, Context.MODE_PRIVATE,
    )

    fun hasGrant(pluginId: String, grant: ImageHubGrant): Boolean =
        pluginId.isNotBlank() && ':' !in pluginId &&
            grant.permission in prefs.getStringSet(pluginId, emptySet()).orEmpty()

    fun grantedPermissions(pluginId: String): Set<ImageHubGrant> {
        if (pluginId.isBlank() || ':' in pluginId) return emptySet()
        val stored = prefs.getStringSet(pluginId, emptySet()).orEmpty()
        return ImageHubGrant.entries.filterTo(linkedSetOf()) { it.permission in stored }
    }

    fun setGrant(pluginId: String, grant: ImageHubGrant, enabled: Boolean) = synchronized(lock) {
        require(pluginId.isNotBlank() && ':' !in pluginId)
        val current = prefs.getStringSet(pluginId, emptySet()).orEmpty()
        val updated = if (enabled) current + grant.permission else current - grant.permission
        prefs.edit().putStringSet(pluginId, updated).apply()
    }

    fun isAutoShareEnabled(producerId: String): Boolean = prefs.getBoolean("auto:$producerId", false)

    fun setAutoShareEnabled(producerId: String, enabled: Boolean) {
        prefs.edit().putBoolean("auto:$producerId", enabled).apply()
    }

    fun revokeAll(pluginId: String): Boolean = synchronized(lock) {
        if (pluginId.startsWith("auto:")) return@synchronized false
        val removed = prefs.contains(pluginId) || prefs.contains("auto:$pluginId")
        if (removed) prefs.edit().remove(pluginId).remove("auto:$pluginId").commit()
        pending.values.removeAll { it.ticket.targetPluginId == pluginId }
        removed
    }

    internal fun issue(
        imageId: String,
        pluginId: String,
        slot: String,
        replacePending: Boolean = false,
    ) = synchronized(lock) {
        val now = System.currentTimeMillis()
        expire(now)
        if (pending.values.any { it.ticket.targetPluginId == pluginId && it.ticket.targetSlot == slot }) {
            if (replacePending) {
                pending.values.removeAll { it.ticket.targetPluginId == pluginId && it.ticket.targetSlot == slot }
            } else {
                throw ImageHubException(ImageHubErrorCode.SLOT_OCCUPIED)
            }
        }
        val ticket = ImageHubTransferTicket(UUID.randomUUID().toString(), imageId, pluginId, slot, now)
        pending[ticket.ticketId] = Pending(ticket, now + 120_000L)
        ticket
    }

    internal fun validate(ticketId: String, pluginId: String, imageId: String? = null): ImageHubTransferTicket? =
        synchronized(lock) {
            expire(System.currentTimeMillis())
            val ticket = pending[ticketId]?.ticket ?: return@synchronized null
            if (ticket.targetPluginId != pluginId || (imageId != null && ticket.hubImageId != imageId)) {
                return@synchronized null
            }
            ticket
        }

    internal fun consume(ticketId: String, pluginId: String, imageId: String? = null): ImageHubTransferTicket? =
        synchronized(lock) {
            expire(System.currentTimeMillis())
            val ticket = pending[ticketId]?.ticket ?: return@synchronized null
            if (ticket.targetPluginId != pluginId || (imageId != null && ticket.hubImageId != imageId)) {
                return@synchronized null
            }
            pending.remove(ticketId)
            ticket
        }

    internal fun peek(pluginId: String): ImageHubTransferTicket? = synchronized(lock) {
        expire(System.currentTimeMillis())
        pending.values.firstOrNull { it.ticket.targetPluginId == pluginId }?.ticket
    }

    internal fun forget(imageId: String) = synchronized(lock) {
        pending.values.removeAll { it.ticket.hubImageId == imageId }
    }

    private data class Pending(val ticket: ImageHubTransferTicket, val expiresAt: Long)

    // The uninstall path and the injected service may use distinct store instances.
    private companion object {
        val lock = Any()
        val pending = linkedMapOf<String, Pending>()

        fun expire(now: Long) {
            pending.values.removeAll { now < it.ticket.createdAt || now >= it.expiresAt }
        }
    }
}
