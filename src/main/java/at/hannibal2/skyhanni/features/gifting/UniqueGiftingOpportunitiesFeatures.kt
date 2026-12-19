package at.hannibal2.skyhanni.features.gifting

import at.hannibal2.skyhanni.SkyHanniMod
import at.hannibal2.skyhanni.api.event.HandleEvent
import at.hannibal2.skyhanni.data.ProfileStorageData
import at.hannibal2.skyhanni.data.WinterApi
import at.hannibal2.skyhanni.events.chat.SkyHanniChatEvent
import at.hannibal2.skyhanni.events.entity.generic.EntityEnterWorldEvent
import at.hannibal2.skyhanni.events.entity.generic.EntityLeaveWorldEvent
import at.hannibal2.skyhanni.events.entity.update.EntityCustomNameUpdateEvent
import at.hannibal2.skyhanni.mixins.hooks.RenderLivingEntityHelper
import at.hannibal2.skyhanni.skyhannimodule.SkyHanniModule
import at.hannibal2.skyhanni.utils.ColorUtils.addAlpha
import at.hannibal2.skyhanni.utils.EntityUtils
import at.hannibal2.skyhanni.utils.EntityUtils.getEntitiesNearby
import at.hannibal2.skyhanni.utils.EntityUtils.isNpc
import at.hannibal2.skyhanni.utils.LorenzColor
import at.hannibal2.skyhanni.utils.RegexUtils.matchMatcher
import at.hannibal2.skyhanni.utils.SkyBlockUtils
import at.hannibal2.skyhanni.utils.compat.formattedTextCompatLessResets
import at.hannibal2.skyhanni.utils.getLorenzVec
import at.hannibal2.skyhanni.utils.repopatterns.RepoPattern
import net.minecraft.client.player.RemotePlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player

@SkyHanniModule
object UniqueGiftingOpportunitiesFeatures {

    private val playerList: MutableSet<String>?
        get() = ProfileStorageData.playerSpecific?.winter?.playersThatHaveBeenGifted

    private val patternGroup = RepoPattern.group("event.winter.uniquegifts")

    /**
     * REGEX-TEST: +1 Unique Gift given! To oBlazin!
     */
    private val giftedPattern by patternGroup.pattern(
        "gifted.colorless",
        "\\+1 Unique Gift given! To (?<player>.+)!",
    )

    private fun hasGiftedPlayer(player: Player) = playerList?.contains(player.name.formattedTextCompatLessResets()) == true

    private fun addGiftedPlayer(playerName: String) {
        playerList?.add(playerName)
    }

    private val config get() = SkyHanniMod.feature.event.gifting.giftingOpportunities

    private fun isHoldingGift() = !config.highlighWithGiftOnly || GiftApi.isHoldingGift()
    private fun isEnabled() = isHoldingGift() && config.enabled && WinterApi.isDecember()

    @Suppress("UnusedPrivateProperty")
    private const val HAS_NOT_GIFTED_NAMETAG = "§a§lꤥ"
    private const val HAS_GIFTED_NAMETAG = "§c§lꤥ"

    private fun analyzeArmorStand(entity: ArmorStand) {
        if (!config.useArmorStandDetection) return
        if (entity.name.formattedTextCompatLessResets() != HAS_GIFTED_NAMETAG) return

        val matchedPlayer = entity.getLorenzVec().getEntitiesNearby<Player>(2.0)
            .singleOrNull { !it.isNpc() } ?: return
        addGiftedPlayer(matchedPlayer.name.formattedTextCompatLessResets())
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onEntityChangeName(event: EntityCustomNameUpdateEvent<ArmorStand>) {
        analyzeArmorStand(event.entity)
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onEntityJoinWorld(event: EntityEnterWorldEvent<Entity>) {
        val entity = event.entity
        if (entity is RemotePlayer) registerPlayer(entity)
        if (entity is ArmorStand) analyzeArmorStand(entity)
    }

    /**
     * Entity ids of players that already have a highlight registered in [RenderLivingEntityHelper] for the current world.
     */
    private val registeredPlayers = mutableSetOf<Int>()

    /**
     * [EntityEnterWorldEvent] only fires once per player, and only gets handled while we already know we are on SkyBlock.
     * Players that spawned before that (e.g. right after joining SkyBlock from a lobby, before the Hypixel location packet
     * arrived) would otherwise never get highlighted, so we periodically pick up all players we have not registered yet.
     */
    @HandleEvent(onlyOnSkyblock = true)
    fun onSecondPassed() {
        if (!config.enabled || !WinterApi.isDecember()) return
        for (player in EntityUtils.getPlayerEntities()) {
            registerPlayer(player)
        }
    }

    @HandleEvent
    fun onEntityLeaveWorld(event: EntityLeaveWorldEvent<RemotePlayer>) {
        registeredPlayers.remove(event.entity.id)
    }

    @HandleEvent
    fun onWorldChange() {
        registeredPlayers.clear()
    }

    private fun registerPlayer(entity: RemotePlayer) {
        if (entity.isNpc()) return
        if (!registeredPlayers.add(entity.id)) return

        RenderLivingEntityHelper.setEntityColor(
            entity,
            LorenzColor.DARK_GREEN.toColor().addAlpha(127),
        ) { shouldHighlight(entity) }
    }

    // The ironman/bingo nametag suffix comes from the scoreboard team, which may not be known yet when the player spawns,
    // so this has to be checked when rendering instead of only once on spawn.
    private fun shouldHighlight(entity: RemotePlayer) =
        isEnabled() && !hasGiftedPlayer(entity) && !isIronman(entity) && !isBingo(entity)

    private fun isBingo(entity: LivingEntity) =
        !SkyBlockUtils.isBingoProfile && entity.displayName.string.endsWith("Ⓑ")

    private fun isIronman(entity: LivingEntity) =
        !SkyBlockUtils.noTradeMode && entity.displayName.string.endsWith("♲")

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: SkyHanniChatEvent.Allow) {
        giftedPattern.matchMatcher(event.cleanMessage) {
            addGiftedPlayer(group("player"))
            UniqueGiftCounter.addUniqueGift()
        }
    }
}
