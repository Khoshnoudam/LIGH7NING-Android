package com.v2ray.ang.account

/** Transactional fixture. This type and every fixture code live in the debug source set. */
internal class DemoLedger(
    private val groups: MutableMap<String, DemoGroup> = mutableMapOf(),
    private val trialUsers: MutableSet<String> = mutableSetOf(),
    private var clock: DemoClock? = null,
) {
    data class DemoGroup(val started: Long, val expires: Long, val devices: MutableMap<String, Long>)
    data class DemoClock(val boot: Int, val elapsed: Long, val time: Long)
    private data class Rule(val plan: SubscriptionPlan, val number: Int)
    private enum class Action { NEW, RENEW, UPGRADE }

    fun now(boot: Int, elapsed: Long, wall: Long): Long {
        val previous = clock
        val time = when {
            previous == null -> wall
            previous.boot == boot && elapsed >= previous.elapsed -> previous.time + elapsed - previous.elapsed
            // This fixture has no trusted external clock after reboot. Existing grants close immediately.
            else -> maxOf(wall, groups.values.maxOfOrNull { it.expires } ?: previous.time)
        }
        clock = DemoClock(boot, elapsed, time)
        return time
    }

    @Synchronized
    fun validate(code: String, kind: RedemptionKind, planId: String?, device: String, now: Long): ValidateReply {
        failures[code]?.let { return ValidateReply(it) }
        val rule = rules[code] ?: return ValidateReply(CodeStatus.INVALID_CODE)
        if (rule.plan.trial != (kind == RedemptionKind.TRIAL) || planId != null && planId != rule.plan.id) {
            return ValidateReply(CodeStatus.PLAN_MISMATCH)
        }
        val group = groups[code]
        val participants = group?.devices.orEmpty()
        val remaining = (rule.plan.maxDevices - participants.size).coerceAtLeast(0)
        val result = when {
            group != null && group.expires <= now -> CodeStatus.EXPIRED_CODE
            device in participants -> CodeStatus.VALID
            rule.plan.trial && device in trialUsers -> CodeStatus.TRIAL_ALREADY_USED
            rule.plan.trial && existingPaid(device, now) != null -> CodeStatus.PLAN_MISMATCH
            action(rule) == Action.RENEW && existingPaid(device, now) == null -> CodeStatus.PLAN_MISMATCH
            rule.plan.maxDevices == 1 && remaining == 0 -> CodeStatus.ACTIVE_ON_ANOTHER_DEVICE
            remaining == 0 -> CodeStatus.DEVICE_LIMIT_REACHED
            else -> CodeStatus.VALID
        }
        return ValidateReply(result, rule.plan, remaining)
    }

    @Synchronized
    fun activate(code: String, kind: RedemptionKind, planId: String?, device: String, now: Long): ActivateReply {
        val decision = validate(code, kind, planId, device, now)
        if (decision.status != CodeStatus.VALID) return ActivateReply(decision.status)
        val rule = rules.getValue(code)
        val group = groups.getOrPut(code) {
            val prior = existingPaid(device, now)
            val expiryBase = if (action(rule) == Action.RENEW) prior?.expires ?: now else now
            val transfer = when (action(rule)) {
                Action.NEW -> mutableMapOf()
                else -> prior?.devices?.toMutableMap() ?: mutableMapOf()
            }
            DemoGroup(now, expiryBase + rule.plan.durationSeconds * 1_000, transfer)
        }
        group.devices.putIfAbsent(device, now)
        if (rule.plan.trial) trialUsers += device
        return ActivateReply(CodeStatus.ACTIVATED, TimedGrant(grant(rule.plan, group, device, now), now))
    }

    @Synchronized
    fun status(device: String, now: Long): TimedGrant {
        val history = groups.filterValues { device in it.devices }
        val chosen = history.entries.maxWithOrNull(
            compareBy({ it.value.expires > now }, { rules.getValue(it.key).plan.trial.not() }, { it.value.expires })
        )
        val current = chosen?.let { (code, group) -> grant(rules.getValue(code).plan, group, device, now) }
            ?: AccessGrant(AccessStatus.NO_SUBSCRIPTION)
        return TimedGrant(current, now)
    }

    private fun existingPaid(device: String, now: Long): DemoGroup? = groups.entries
        .filter { (code, group) -> !rules.getValue(code).plan.trial && device in group.devices && group.expires > now }
        .maxByOrNull { it.value.expires }?.value

    private fun action(rule: Rule): Action = when (rule.number) {
        2 -> Action.RENEW
        3 -> Action.UPGRADE
        else -> Action.NEW
    }

    private fun grant(plan: SubscriptionPlan, group: DemoGroup, device: String, now: Long): AccessGrant {
        val expired = group.expires <= now
        val status = if (plan.trial) {
            if (expired) AccessStatus.EXPIRED_FREE_TRIAL else AccessStatus.ACTIVE_FREE_TRIAL
        } else if (expired) AccessStatus.EXPIRED_SUBSCRIPTION else AccessStatus.ACTIVE_SUBSCRIPTION
        return AccessGrant(
            status, plan, group.started, group.expires, minOf(group.expires, now + 900_000), !expired,
            group.devices.map { (install, time) ->
                RegisteredDevice(install, if (install == device) "Android" else "Android ${install.take(4)}",
                    "Android", time, time, install == device, !expired)
            },
        )
    }

    companion object {
        private const val DAY = 86_400L
        private val premium = SubscriptionPlan("demo-five", "Premium · Demo", "", 30 * DAY, 5,
            isAvailable = true, displayOrder = 2)
        private val single = SubscriptionPlan("demo-single", "Single device · Demo", "", 30 * DAY, 1,
            isAvailable = true, displayOrder = 1)
        val dual = SubscriptionPlan("demo-dual", "Two devices · Demo", "", 30 * DAY, 2,
            isAvailable = true, displayOrder = 3)
        const val DUAL_CODE = "DEMODUAL00000001"
        private val trial = SubscriptionPlan("demo-trial", "Free Trial · Demo", "", 3600, 1,
            isAvailable = true, displayOrder = 3, trial = true)
        private val shortTrial = trial.copy(id = "demo-trial-short", name = "Short Trial · Demo", durationSeconds = 90)
        val plans = listOf(single, premium, dual, trial, shortTrial)
        private val rules = mapOf(
            "DEMOPLAN00000001" to Rule(premium, 1), "DEMOSOLO00000001" to Rule(single, 1),
            "DEMOPLAN00000002" to Rule(premium, 2), "DEMOPLAN00000003" to Rule(premium.copy(durationSeconds = 60 * DAY), 3),
            "DEMOTRIA00000001" to Rule(trial, 1), "DEMOTRIA00000002" to Rule(shortTrial, 1),
            DUAL_CODE to Rule(dual, 1),
        ) + (1..10).associate { number -> "DEMOHOUR0000${number.toString().padStart(4, '0')}" to Rule(trial, 1) }
        private val failures = mapOf(
            "DEMOFAIL00000001" to CodeStatus.EXPIRED_CODE,
            "DEMOFAIL00000002" to CodeStatus.REVOKED_CODE,
            "DEMOFAIL00000003" to CodeStatus.ALREADY_REDEEMED,
            "DEMOFAIL00000004" to CodeStatus.NETWORK_ERROR,
            "DEMOFAIL00000005" to CodeStatus.RATE_LIMITED,
        )
    }
}
