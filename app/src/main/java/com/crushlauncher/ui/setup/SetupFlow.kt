package com.crushlauncher.ui.setup

enum class SetupStep { Location, Stocks, Listings, Music, Extras, Look }

/** The order of the screens lives only here. */
val SETUP_STEPS = SetupStep.entries.toList()

/** Next step, or null when [from] was the last one (setup is over). Skipping a step is the same move as finishing it. */
fun <S> stepAfter(steps: List<S>, from: S): S? = steps.getOrNull(steps.indexOf(from) + 1)

/** Previous step; the first step stays put. */
fun <S> stepBefore(steps: List<S>, from: S): S = steps.getOrElse(steps.indexOf(from) - 1) { from }
