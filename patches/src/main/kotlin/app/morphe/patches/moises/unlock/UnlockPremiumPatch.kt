/*
 * Copyright 2026 sqzass.
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.moises.unlock

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patches.all.shared.forceBooleanOnce
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val USER_SUBSCRIPTION = "Lai/moises/data/user/model/User\$UserSubscription;"
private const val SUBSCRIPTION_PLAN = "Lai/moises/data/user/model/User\$SubscriptionPlan;"

@Suppress("unused")
val unlockPremiumPatch = patch(
    name = "Unlock Premium",
    description = "Unlocks Moises Premium + Pro (forces the subscription gates to premium/pro).",
) {
    compatibleWith(
        Compatibility(
            name = "Moises: The Musician's App",
            packageName = "ai.moises",
            targets = listOf(
                AppTarget(version = "2.143.0", versionCode = 1912),
            ),
        ),
    )

    execute {
        val userSub = mutableClassDefByOrNull(USER_SUBSCRIPTION)
            ?: throw PatchException("Moises: User\$UserSubscription not found (version drift?)")

        // Gate 1: isPremium()Z — the central premium check (~30 call sites).
        val isPremium = userSub.methods?.singleOrNull {
            it.name == "isPremium" && it.returnType == "Z" && it.parameterTypes.isEmpty()
        } ?: throw PatchException("Moises: UserSubscription.isPremium()Z not found (version drift?)")
        isPremium.forceBooleanOnce(true, "UserSubscription.isPremium")

        // Gate 2: isPro()Z — same, for the Pro tier.
        val isPro = userSub.methods?.singleOrNull {
            it.name == "isPro" && it.returnType == "Z" && it.parameterTypes.isEmpty()
        } ?: throw PatchException("Moises: UserSubscription.isPro()Z not found (version drift?)")
        isPro.forceBooleanOnce(true, "UserSubscription.isPro")

        // Gate 3: getSubscriptionPlan() — force Pro so the paywall decision
        // logic (byc) maps the plan to the Pro result instead of Free.
        val getPlan = userSub.methods?.singleOrNull {
            it.name == "getSubscriptionPlan" &&
                it.returnType == SUBSCRIPTION_PLAN &&
                it.parameterTypes.isEmpty()
        } ?: throw PatchException("Moises: UserSubscription.getSubscriptionPlan() not found (version drift?)")

        val impl = getPlan.implementation
            ?: throw PatchException("Moises: getSubscriptionPlan() has no implementation")
        val hits = impl.instructions.withIndex()
            .filter { (_, ins) ->
                ins.opcode == Opcode.IGET_OBJECT &&
                    ins.getReference<FieldReference>()?.let {
                        it.definingClass == USER_SUBSCRIPTION && it.name == "subscriptionPlan"
                    } == true
            }
            .map { it.index }
        if (hits.isEmpty()) {
            throw PatchException("Moises: subscriptionPlan iget not found in getSubscriptionPlan() (version drift?)")
        }
        getPlan.replaceInstruction(hits.first(), "sget-object p0, $SUBSCRIPTION_PLAN->Pro:$SUBSCRIPTION_PLAN")
    }
}
