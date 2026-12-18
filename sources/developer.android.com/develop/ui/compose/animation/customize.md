# Customize animations
Source: https://developer.android.com/develop/ui/compose/animation/customize

Many of the Animation APIs commonly accept parameters for customizing their behavior.

## Customize animations with the `AnimationSpec` parameter

Most animation APIs allow developers to customize animation specifications by an optional `AnimationSpec` parameter.

```
val alpha: Float by animateFloatAsState(
targetValue = if (enabled) 1f else 0.5f,
// Configure the animation duration and easing.
animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
label = "alpha"
)
```

There are different kinds of `AnimationSpec` for creating different types of animation.

### Create physics-based animation with `spring`

`spring` creates a physics-based animation between start and end values. It takes 2 parameters: `dampingRatio` and `stiffness`.

`dampingRatio` defines how bouncy the spring should be. The default value is `Spring.DampingRatioNoBouncy`.
**Figure 1**. Setting different spring damping ratios.

`stiffness` defines how fast the spring should move toward the end value. The default value is `Spring.StiffnessMedium`.
**Figure 2**. Setting different spring stiffness.

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = spring(
dampingRatio = Spring.DampingRatioHighBouncy,
stiffness = Spring.StiffnessMedium
),
label = "spring spec"
)
```

`spring` can handle interruptions more smoothly than duration-based `AnimationSpec` types because it guarantees the continuity of velocity when target value changes amid animations. `spring` is used as the default AnimationSpec by many animation APIs, such as `animate*AsState` and `updateTransition`.

For example, if we apply a `spring` config to the following animation that is driven by user touch, when interrupting the animation as it is progressing, you can see that using `tween` doesn't respond as smoothly as using `spring`.
**Figure 3**. Setting `tween` versus `spring` specs for animation, and interrupting it.

### Animate between start and end values with easing curve with `tween`

`tween` animates between start and end values over the specified `durationMillis` using an easing curve. `tween` is short for the word between - as it goes _between_ two values.

You can also specify `delayMillis` to postpone the start of the animation.

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = tween(
durationMillis = 300,
delayMillis = 50,
easing = LinearOutSlowInEasing
),
label = "tween delay"
)
```

See Easing for more information.

### Animate to specific values at certain timings with `keyframes`

`keyframes` animates based on the snapshot values specified at different timestamps in the duration of the animation. At any given time, the animation value will be interpolated between two keyframe values. For each of these keyframes, Easing can be specified to determine the interpolation curve.

It is optional to specify the values at 0 ms and at the duration time. If you do not specify these values, they default to the start and end values of the animation, respectively.

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = keyframes {
durationMillis = 375
0.0f at 0 using LinearOutSlowInEasing // for 0-15 ms
0.2f at 15 using FastOutLinearInEasing // for 15-75 ms
0.4f at 75 // ms
0.4f at 225 // ms
},
label = "keyframe"
)
```

To move 2D values such as `Offset`, `IntOffset`, or `DpOffset` along a curved arc between keyframes instead of a straight line, chain `using` with `ArcMode`. Choose `ArcMode.ArcAbove` or `ArcMode.ArcBelow` for quarter-ellipse arcs, or `ArcMode.ArcLinear` for a straight segment:

```
val offset by animateOffsetAsState(
targetValue = Offset(300f, 300f),
animationSpec = keyframes {
durationMillis = 500
// Arc below from 0 ms to 250 ms.
Offset(0f, 0f) at 0 using ArcMode.ArcBelow using FastOutSlowInEasing
// Arc above from 250 ms to 500 ms.
Offset(150f, 200f) at 250 using ArcMode.ArcAbove
},
label = "keyframe arc mode"
)
```

### Animate between keyframes smoothly with `keyframesWithSpline`

To create an animation that follows a smooth curve as it transitions between values, you can use `keyframesWithSpline` instead of `keyframes` animation specs.

```
val offset by animateOffsetAsState(
targetValue = Offset(300f, 300f),
animationSpec = keyframesWithSpline {
durationMillis = 6000
Offset(0f, 0f) at 0
Offset(150f, 200f) atFraction 0.5f
Offset(0f, 100f) atFraction 0.7f
}
)
```

Spline-based keyframes are particularly useful for 2D movement of items on screen.

The following videos showcase the differences between `keyframes` and `keyframesWithSpline` given the same set of x, y coordinates that a circle should follow.
|  `keyframes`   |  `keyframesWithSpline`
|     |

As you can see, the spline-based keyframes offer smoother transitions between points, as they use bezier curves to smoothly animate between items. This spec is useful for a preset animation. However, if you're working with user-driven points, it's preferable to use springs to achieve a similar smoothness between points because those are interruptible.

### Repeat an animation with `repeatable`

`repeatable` runs a duration-based animation (such as `tween` or `keyframes`) repeatedly until it reaches the specified iteration count. You can pass the `repeatMode` parameter to specify whether the animation should repeat by starting from the beginning (`RepeatMode.Restart`) or from the end (`RepeatMode.Reverse`).

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = repeatable(
iterations = 3,
animation = tween(durationMillis = 300),
repeatMode = RepeatMode.Reverse
),
label = "repeatable spec"
)
```

Pass `initialStartOffset` with a `StartOffset` to `repeatable` or `infiniteRepeatable` to offset only the start of the animation, rather than every iteration. Use `StartOffsetType.Delay` to wait before starting, or `StartOffsetType.FastForward` to jump ahead to a specific play time:

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = repeatable(
iterations = 3,
animation = tween(durationMillis = 300),
repeatMode = RepeatMode.Reverse,
initialStartOffset = StartOffset(
offsetMillis = 100,
offsetType = StartOffsetType.FastForward
)
),
label = "repeatable start offset"
)
```

### Repeat an animation infinitely with `infiniteRepeatable`

`infiniteRepeatable` is like `repeatable`, but it repeats for an infinite amount of iterations.

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = infiniteRepeatable(
animation = tween(durationMillis = 300),
repeatMode = RepeatMode.Reverse
),
label = "infinite repeatable"
)
```

In tests using `ComposeTestRule`, animations using `infiniteRepeatable` are not run. The component will be rendered using the initial value of each animated value.

### Immediately snap to end value with `snap`

`snap` is a special `AnimationSpec` that immediately switches the value to the end value. You can specify `delayMillis` in order to delay the start of the animation.

```
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = snap(delayMillis = 50),
label = "snap spec"
)
```
**Note:** In the View system, you needed to use `ObjectAnimator` for duration-based animations, and `SpringAnimation` for physics-based animation. It was not straightforward to use these two different animation APIs simultaneously. `AnimationSpec` in Compose allows you to handle these in a unified manner.

## Set a custom easing function

Duration-based `AnimationSpec` operations (such as `tween` or `keyframes`) use `Easing` to adjust an animation's fraction. This allows the animating value to speed up and slow down, rather than moving at a constant rate. Fraction is a value between 0 (start) and 1.0 (end) indicating the current point in the animation.

Easing is in fact a function that takes a fraction value between 0 and 1.0 and returns a float. The returned value can be outside the boundary to represent overshoot or undershoot. A custom Easing can be created like the code below.

```
val CustomEasing = Easing { fraction -> fraction * fraction }

@Composable
fun EasingUsage() {
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = tween(
durationMillis = 300,
easing = CustomEasing
),
label = "custom easing"
)
// ……
}
```

Compose provides several built-in `Easing` functions that cover most use cases. See Speed - Material Design for more information about what Easing to use depending on your scenario.
- `FastOutSlowInEasing`
- `LinearOutSlowInEasing`
- `FastOutLinearInEasing`
- `LinearEasing`
- `CubicBezierEasing`
- `Ease`
- `EaseIn`
- `EaseOut`
- `EaseInOut`

Compose also provides `EaseIn*`, `EaseOut*`, and `EaseInOut*` presets for the sine, quad, cubic, quart, quint, expo, circ, back, elastic, and bounce curves. Examples are `EaseInSine`, `EaseOutBack`, and `EaseInOutBounce`. For the full list, see `Ease` and related presets in the API reference.

For a curve with multiple segments that a single `CubicBezierEasing` can't represent, create a `Path` from `(0f, 0f)` to `(1f, 1f)` and pass it to `PathEasing`. The `Path` must increase monotonically along the x-axis. Don't call `close` on it:

```
val pathEasing = remember {
val path = Path().apply {
moveTo(0f, 0f)
cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
}
PathEasing(path)
}
val value by animateFloatAsState(
targetValue = 1f,
animationSpec = tween(
durationMillis = 500,
easing = pathEasing
),
label = "path easing"
)
```
**Note:** Easing objects work the same way as instances of `Interpolator` classes in the platform. Instead of the `getInterpolation()` method, it has the `transform()` method.

## Animate custom data types by converting to and from `AnimationVector`

Most Compose animation APIs support `Float`, `Color`, `Dp`, and other basic data types as animation values by default, but you sometimes need to animate other data types including your custom ones. During animation, any animating value is represented as an `AnimationVector`. The value is converted into an `AnimationVector` and vice versa by a corresponding `TwoWayConverter` so that the core animation system can handle them uniformly. For example, an `Int` is represented as an `AnimationVector1D` that holds a single float value. `TwoWayConverter` for `Int` looks like this:

```
val IntToVector: TwoWayConverter<Int, AnimationVector1D> =
TwoWayConverter({ AnimationVector1D(it.toFloat()) }, { it.value.toInt() })
```

`Color` is essentially a set of 4 values, red, green, blue, and alpha, so `Color` is converted into an `AnimationVector4D` that holds 4 float values. In this manner, every data type used in animations is converted to either `AnimationVector1D`, `AnimationVector2D`, `AnimationVector3D`, or `AnimationVector4D` depending on its dimensionality. This allows different components of the object to be animated independently, each with their own velocity tracking. Built-in converters for basic data types can be accessed using converters such as `Color.VectorConverter` or `Dp.VectorConverter`.

When you want to add support for a new data type as an animating value, you can create your own `TwoWayConverter` and provide it to the API. For example, you can use `animateValueAsState` to animate your custom data type like this:

```
data class MySize(val width: Dp, val height: Dp)

@Composable
fun MyAnimation(targetSize: MySize) {
val animSize: MySize by animateValueAsState(
targetSize,
TwoWayConverter(
convertToVector = { size: MySize ->
// Extract a float value from each of the `Dp` fields.
AnimationVector2D(size.width.value, size.height.value)
},
convertFromVector = { vector: AnimationVector2D ->
MySize(vector.v1.dp, vector.v2.dp)
}
),
label = "size"
)
}
```

The following list includes some built-in `VectorConverter`s:
- `Color.VectorConverter`
- `Dp.VectorConverter`
- `Offset.VectorConverter`
- `Int.VectorConverter`
- `Float.VectorConverter`
- `IntSize.VectorConverter`

## Recommended for you
- Note: link text is displayed when JavaScript is off
- Value-based animations
- Iterative code development
- Animations in Compose

Previous  arrow_back   Animated vector images

Next  Test animations   arrow_forward
