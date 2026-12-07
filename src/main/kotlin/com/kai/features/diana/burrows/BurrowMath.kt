package com.kai.features.diana.burrows

import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Least squares fit of a polynomial of [degree] to points (x, y). */
class PolynomialFitter(private val degree: Int) {
    private val xs = mutableListOf<Double>()
    private val ys = mutableListOf<Double>()

    fun addPoint(x: Double, y: Double) {
        xs += x
        ys += y
    }

    fun reset() {
        xs.clear()
        ys.clear()
    }

    /** The coefficients, lowest power first: the normal equations (XᵀX)c = Xᵀy, solved by Gaussian elimination. */
    fun fit(): DoubleArray? {
        val n = degree + 1
        val a = Array(n) { DoubleArray(n + 1) }
        for ((x, y) in xs.zip(ys)) {
            val powers = DoubleArray(n) { x.pow(it) }
            for (row in 0 until n) {
                for (col in 0 until n) a[row][col] += powers[row] * powers[col]
                a[row][n] += powers[row] * y
            }
        }
        for (col in 0 until n) {
            val pivot = (col until n).maxByOrNull { abs(a[it][col]) } ?: return null
            if (abs(a[pivot][col]) < 1e-12) return null
            val swap = a[col]; a[col] = a[pivot]; a[pivot] = swap
            for (row in 0 until n) {
                if (row == col) continue
                val factor = a[row][col] / a[col][col]
                for (k in col..n) a[row][k] -= factor * a[col][k]
            }
        }
        return DoubleArray(n) { a[it][n] / a[it][it] }
    }
}

/** A 3D curve: one polynomial per axis, coefficients lowest power first. */
class BezierCurve(private val coefficients: List<DoubleArray>) {
    fun at(t: Double): Vec3 = Vec3(eval(coefficients[0], t), eval(coefficients[1], t), eval(coefficients[2], t))

    fun derivativeAt(t: Double): Vec3 = Vec3(derive(coefficients[0], t), derive(coefficients[1], t), derive(coefficients[2], t))

    private fun eval(c: DoubleArray, t: Double) = c.indices.reversed().fold(0.0) { acc, i -> acc * t + c[i] }

    private fun derive(c: DoubleArray, t: Double) = (c.size - 1 downTo 1).fold(0.0) { acc, i -> acc * t + c[i] * i }
}

/**
 * Fits a curve through the particles of the Diana spade's trail (like SkyHanni's ParticlePathBezierFitter). The
 * trail is the start of a Bézier curve that ends at the burrow; its start direction and pitch say how far.
 */
class ParticlePathFitter(private val degree: Int) {
    val points = mutableListOf<Vec3>()
    private val fitters = List(3) { PolynomialFitter(degree) }
    private var curve: BezierCurve? = null

    fun count() = points.size

    fun reset() {
        points.clear()
        fitters.forEach { it.reset() }
        curve = null
    }

    /** Adds [location] if it continues the trail: close to the last point and not a repeat. */
    fun tryAdd(location: Vec3, maxDistanceToLast: Double): Boolean {
        val last = points.lastOrNull()
        if (last == null) {
            addPoint(location)
            return false
        }
        if (last.distanceTo(location) > maxDistanceToLast) return false
        // Hypixel repeats positions, sometimes as A, B, A, B: a repeat would stall the curve
        if (points.any { it.distanceToSqr(location) < 0.0001 }) return false
        addPoint(location)
        return true
    }

    private fun addPoint(point: Vec3) {
        val t = points.size.toDouble()
        fitters[0].addPoint(t, point.x)
        fitters[1].addPoint(t, point.y)
        fitters[2].addPoint(t, point.z)
        points += point
        curve = null
    }

    private fun fit(): BezierCurve? {
        if (points.size <= degree) return null
        curve?.let { return it }
        val coefficients = fitters.map { it.fit() ?: return null }
        return BezierCurve(coefficients).also { curve = it }
    }

    /** Where the trail ends: the burrow. */
    fun solve(): Vec3? {
        val curve = fit() ?: return null
        val derivative = curve.derivativeAt(0.0)
        val length = derivative.length()
        if (length < 1e-9) return null
        val controlPointDistance = sqrt(24 * sin(pitchFromDerivative(derivative) - PI) + 25)
        val t = 3 * controlPointDistance / length
        return curve.at(t).takeIf { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() }
    }

    /** Solves y = atan2(sin(x) - 0.75, cos(x)) for x, by bisection. */
    private fun pitchFromDerivative(derivative: Vec3): Double {
        val xzLength = sqrt(derivative.x * derivative.x + derivative.z * derivative.z)
        val pitch = -atan2(derivative.y, xzLength)
        var guess = pitch
        var result = atan2(sin(guess) - 0.75, cos(guess))
        var max = PI / 2
        var min = -PI / 2
        repeat(100) {
            if (result < pitch) {
                min = guess
            } else {
                max = guess
            }
            guess = (min + max) / 2
            result = atan2(sin(guess) - 0.75, cos(guess))
            if (result == pitch) return guess
        }
        return guess
    }
}

/** A ray with a normalized [direction]. */
data class Ray(val origin: Vec3, val direction: Vec3)

object RayMath {
    private const val EPSILON = 1e-6

    /** The point where [ray] leaves [box] (the ray starts inside it), or null. */
    fun exitPoint(box: AABB, ray: Ray): Vec3? {
        val min = doubleArrayOf(box.minX, box.minY, box.minZ)
        val max = doubleArrayOf(box.maxX, box.maxY, box.maxZ)
        val origin = ray.origin.toArray()
        val direction = ray.direction.toArray()
        var tMin = -Double.MAX_VALUE
        var tMax = Double.MAX_VALUE
        for (i in 0..2) {
            if (abs(direction[i]) < EPSILON) {
                if (origin[i] < min[i] || origin[i] > max[i]) return null
            } else {
                var t1 = (min[i] - origin[i]) / direction[i]
                var t2 = (max[i] - origin[i]) / direction[i]
                if (t1 > t2) t1 = t2.also { t2 = t1 }
                tMin = maxOf(tMin, t1)
                tMax = minOf(tMax, t2)
                if (tMin > tMax) return null
            }
        }
        if (tMax < 0) return null
        return ray.origin.add(ray.direction.scale(tMax))
    }

    /** The point of [ray] whose coordinate [axis] (0 x, 1 y, 2 z) is [value], or null when parallel to it. */
    fun pointOnRay(ray: Ray, axis: Int, value: Double): Vec3? {
        val component = ray.direction.toArray()[axis]
        if (abs(component) < EPSILON) return null
        val t = (value - ray.origin.toArray()[axis]) / component
        return ray.origin.add(ray.direction.scale(t))
    }

    /** Distance from [point] to [ray], or MAX_VALUE when the point is behind the ray's start. */
    fun distanceToRay(ray: Ray, point: Vec3): Double {
        val t = point.subtract(ray.origin).dot(ray.direction)
        if (t < 0) return Double.MAX_VALUE
        return ray.origin.add(ray.direction.scale(t)).distanceTo(point)
    }

    fun Vec3.toArray() = doubleArrayOf(x, y, z)
}

fun Vec3.toBlock(): BlockPos = BlockPos.containing(this)

fun BlockPos.center(): Vec3 = Vec3(x + 0.5, y + 0.5, z + 0.5)
