package com.gurkhafury.app.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** Material Motion (M3 spec) easings and durations, built from Compose animation primitives. */
object Motion {
  val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
  val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
  val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
  const val Long = 400
  const val Medium = 300
  const val Short = 200
}

/** Shared axis (X): screens in a flow. Forward slides left, backward slides right; ~30dp travel on a 360dp-wide phone. */
fun sharedAxisX(forward: Boolean): ContentTransform {
  val dir = if (forward) 1 else -1
  val enter: EnterTransition = slideInHorizontally(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) { dir * it / 12 } +
    fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing))
  val exit: ExitTransition = slideOutHorizontally(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { -dir * it / 12 } +
    fadeOut(tween(90, easing = FastOutLinearInEasing))
  return enter togetherWith exit
}

/** Fade through: switching between top-level destinations (bottom navigation tabs). */
fun fadeThrough(): ContentTransform =
  (fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) + scaleIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing), initialScale = 0.92f)) togetherWith
    fadeOut(tween(90, easing = FastOutLinearInEasing))
