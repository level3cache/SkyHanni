package at.hannibal2.skyhanni.mixins.hooks

import at.hannibal2.skyhanni.api.event.HandleEvent
import at.hannibal2.skyhanni.data.GlobalRender
import at.hannibal2.skyhanni.events.RenderEntityOutlineEvent
import at.hannibal2.skyhanni.events.entity.generic.EntityLeaveWorldEvent
import at.hannibal2.skyhanni.skyhannimodule.SkyHanniModule
import at.hannibal2.skyhanni.utils.DelayedRun
import at.hannibal2.skyhanni.utils.EntityUtils.hasVisibleEquipment
import com.mojang.blaze3d.systems.RenderSystem
import net.azureaaron.renderchest.api.CustomGlowCallback
import net.azureaaron.renderchest.api.GlowConstants
import net.minecraft.util.ARGB
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import java.awt.Color

@SkyHanniModule
object RenderLivingEntityHelper {
    private data class EntityGlowData(val rgb: Int, val condition: () -> Boolean)

    /**
     * Entity id -> all highlights registered for that entity, keyed by the call site that registered them.
     *
     * Multiple features can want to highlight the same entity, e.g. players are highlighted by Unique Gifting Opportunities,
     * Marked Players, Fruit Bowl and Century Party Invitation. Those features register their highlight once with a condition,
     * so if only a single highlight per entity was stored, the last feature to register would silently disable all others,
     * even while its own condition is false (Fruit Bowl and Century Party Invitation register every player while not
     * holding their item, which completely broke Unique Gifting Opportunities).
     *
     * Each lambda call site compiles to its own class, so the class of the condition is used to identify the registering
     * feature: registering again from the same place replaces the old highlight instead of adding another one.
     * The most recently registered highlight whose condition is true is the one rendered.
     */
    // Must be only accessed from the render thread, will throw otherwise.
    private val entityGlowMap = mutableMapOf<Int, LinkedHashMap<Class<*>, EntityGlowData>>()
        get() {
            RenderSystem.assertOnRenderThread()
            return field
        }

    private var currentGlowEvent: RenderEntityOutlineEvent? = null

    init {
        CustomGlowCallback.EVENT.register { entity, _ ->
            // Minecraft already renders all glow as opaque, and non-opaque values are reserved by Render Chest.
            getEntityGlowColor(entity)?.let(ARGB::opaque) ?: GlowConstants.NO_GLOW
        }
    }

    @JvmStatic
    fun postNoXrayOutlineEvent() {
        val event = RenderEntityOutlineEvent()
        currentGlowEvent = event
        event.post()
    }

    fun getEntityGlowColor(entity: Entity): Int? {
        if (GlobalRender.renderDisabled) return null
        if (entity is LivingEntity) {
            if (entity.isInvisible && !entity.hasVisibleEquipment()) return null
            getLivingEntityGlowColor(entity)?.let { return it }
        }
        return getEntityGlowEventColor(entity)
    }

    private fun getEntityGlowEventColor(entity: Entity): Int? =
        currentGlowEvent?.entitiesToOutline?.get(entity)

    private fun getLivingEntityGlowColor(entity: LivingEntity): Int? {
        val glowData = entityGlowMap[entity.id] ?: return null
        return glowData.values.lastOrNull { it.condition() }?.rgb
    }

    @HandleEvent
    private fun onWorldChange() {
        entityGlowMap.clear()
    }

    @HandleEvent
    private fun onEntityLeaveWorld(event: EntityLeaveWorldEvent<LivingEntity>) {
        entityGlowMap.remove(event.entity.id)
    }

    fun <T : LivingEntity> removeEntityColor(entity: T) {
        val entityId = entity.id
        DelayedRun.runOrNextTick {
            entityGlowMap.remove(entityId)
        }
    }

    fun <T : LivingEntity> setEntityColor(entity: T, color: Color, condition: () -> Boolean) {
        val rgb = color.rgb.takeUnless { it == 0 } ?: return
        val entityId = entity.id
        DelayedRun.runOrNextTick {
            val glowData = entityGlowMap.getOrPut(entityId) { LinkedHashMap() }
            // Remove first, so that re-registering moves this highlight to the end (highest priority).
            glowData.remove(condition.javaClass)
            glowData[condition.javaClass] = EntityGlowData(rgb, condition)
        }
    }
}
