package at.hannibal2.skyhanni.features.gifting

import at.hannibal2.skyhanni.api.event.HandleEvent
import at.hannibal2.skyhanni.events.ItemInHandChangeEvent
import at.hannibal2.skyhanni.skyhannimodule.SkyHanniModule
import at.hannibal2.skyhanni.utils.InventoryUtils
import at.hannibal2.skyhanni.utils.ItemUtils.getInternalName
import at.hannibal2.skyhanni.utils.NeuInternalName
import at.hannibal2.skyhanni.utils.RegexUtils.matches
import at.hannibal2.skyhanni.utils.SkyBlockUtils
import at.hannibal2.skyhanni.utils.repopatterns.RepoPattern

@SkyHanniModule
object GiftApi {

    private val patternGroup = RepoPattern.group("event.winter.giftapi")

    /**
     * REGEX-TEST: WHITE_GIFT
     * REGEX-TEST: RED_GIFT
     * REGEX-TEST: GREEN_GIFT
     */
    private val giftNamePattern by patternGroup.pattern(
        "giftname",
        "(?:WHITE|RED|GREEN)_GIFT\$",
    )

    private var holdingGift = false

    fun isHoldingGift() = SkyBlockUtils.inSkyBlock && holdingGift

    @HandleEvent
    fun onWorldChange() {
        holdingGift = false
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onItemInHandChange(event: ItemInHandChangeEvent) {
        holdingGift = event.newItem.isGift()
    }

    /**
     * [ItemInHandChangeEvent] is only fired when the held item changes, and gets dropped while we don't know yet that we are
     * on SkyBlock. Combined with the reset on world change this could leave [holdingGift] stuck on false while holding a
     * gift (until switching hotbar slots), so re-check the actual held item every tick.
     */
    @HandleEvent(onlyOnSkyblock = true)
    private fun onTick() {
        holdingGift = (InventoryUtils.getItemInHand()?.getInternalName() ?: NeuInternalName.NONE).isGift()
    }

    private fun NeuInternalName.isGift() = giftNamePattern.matches(asString())
}
