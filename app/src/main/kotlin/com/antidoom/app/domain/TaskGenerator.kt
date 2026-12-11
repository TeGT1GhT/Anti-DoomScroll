package com.antidoom.app.domain

import com.antidoom.app.data.ExerciseType
import com.antidoom.app.data.TriviaBank
import com.antidoom.app.data.TriviaQuestion
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

// ----------------------------------------------------------------- Математика

data class MathProblem(val text: String, val answer: Int, val level: Int)

// ----------------------------------------------------------------- Логіка

enum class ShapeKind { CIRCLE, SQUARE, TRIANGLE, DIAMOND, HEXAGON, STAR }

data class ShapeToken(val shape: ShapeKind, val colorIndex: Int)

sealed interface LogicPuzzle {
    val title: String

    data class Pattern(
        val sequence: List<ShapeToken>,
        val options: List<ShapeToken>,
        val correctIndex: Int,
    ) : LogicPuzzle {
        override val title = "Патерни: яка фігура наступна?"
    }

    data class Memory(
        val gridSize: Int,
        val targets: Set<Int>,
        val showMs: Long,
    ) : LogicPuzzle {
        override val title = "Блоки пам'яті: запам'ятайте підсвічені клітинки"
    }

    data class NumberSequence(
        val shown: List<Int>,
        val options: List<Int>,
        val correctIndex: Int,
        val rule: String,
    ) : LogicPuzzle {
        override val title = "Послідовності: продовжте ряд"
    }
}

// ----------------------------------------------------------------- Фізичні вправи

data class ExerciseStep(val title: String, val instruction: String, val durationSec: Int, val motion: Int)

data class ExercisePlan(
    val type: ExerciseType,
    val durationSec: Int,
    val steps: List<ExerciseStep>,
    /** Секунди від початку вправи, коли з'являється «перевірка уваги». */
    val attentionChecksAt: List<Int>,
    val attentionWindowMs: Long,
)

// ----------------------------------------------------------------- Ерудиція

data class TriviaItem(val bankIndex: Int, val question: TriviaQuestion, val options: List<String>, val correctIndex: Int)

object TaskGenerator {

    // ---------------- Math
    fun mathProblemCount(level: Float): Int = (3 + ((level - 1f) / 4f * 3f).roundToInt()).coerceIn(3, 6)

    fun mathProblem(level: Int, rnd: Random = Random.Default): MathProblem {
        val l = level.coerceIn(1, 5)
        return when (l) {
            1 -> if (rnd.nextBoolean()) {
                val a = rnd.nextInt(1, 11); val b = rnd.nextInt(1, 11)
                MathProblem("$a + $b", a + b, l)
            } else {
                val a = rnd.nextInt(5, 21); val b = rnd.nextInt(1, a + 1)
                MathProblem("$a − $b", a - b, l)
            }
            2 -> when (rnd.nextInt(3)) {
                0 -> { val a = rnd.nextInt(10, 50); val b = rnd.nextInt(5, 50); MathProblem("$a + $b", a + b, l) }
                1 -> { val a = rnd.nextInt(20, 60); val b = rnd.nextInt(5, a); MathProblem("$a − $b", a - b, l) }
                else -> { val a = rnd.nextInt(2, 6); val b = rnd.nextInt(2, 10); MathProblem("$a × $b", a * b, l) }
            }
            3 -> when (rnd.nextInt(3)) {
                0 -> { val a = rnd.nextInt(25, 100); val b = rnd.nextInt(15, 100); MathProblem("$a + $b", a + b, l) }
                1 -> { val a = rnd.nextInt(3, 10); val b = rnd.nextInt(3, 10); MathProblem("$a × $b", a * b, l) }
                else -> { val b = rnd.nextInt(2, 10); val q = rnd.nextInt(2, 10); MathProblem("${b * q} ÷ $b", q, l) }
            }
            4 -> when (rnd.nextInt(3)) {
                0 -> { val a = rnd.nextInt(11, 20); val b = rnd.nextInt(3, 10); MathProblem("$a × $b", a * b, l) }
                1 -> {
                    val a = rnd.nextInt(40, 120); val b = rnd.nextInt(20, 90); val c = rnd.nextInt(10, a + b)
                    MathProblem("$a + $b − $c", a + b - c, l)
                }
                else -> { val b = rnd.nextInt(3, 13); val q = rnd.nextInt(6, 16); MathProblem("${b * q} ÷ $b", q, l) }
            }
            else -> when (rnd.nextInt(3)) {
                0 -> {
                    val a = rnd.nextInt(12, 26); val b = rnd.nextInt(3, 10); val c = rnd.nextInt(10, 100)
                    MathProblem("$a × $b + $c", a * b + c, l)
                }
                1 -> {
                    val a = rnd.nextInt(5, 20); val b = rnd.nextInt(5, 20); val c = rnd.nextInt(2, 7)
                    MathProblem("($a + $b) × $c", (a + b) * c, l)
                }
                else -> { val b = rnd.nextInt(4, 10); val q = rnd.nextInt(15, 60); MathProblem("${b * q} ÷ $b", q, l) }
            }
        }
    }

    // ---------------- Logic
    fun logicRounds(level: Float, rnd: Random = Random.Default): List<LogicPuzzle> =
        listOf(pattern(level, rnd), memory(level, rnd), sequence(level, rnd)).shuffled(rnd)

    fun pattern(level: Float, rnd: Random = Random.Default): LogicPuzzle.Pattern {
        val period = when {
            level < 2.5f -> 2
            level < 3.75f -> 3
            else -> 4
        }
        val base = mutableListOf<ShapeToken>()
        while (base.size < period) {
            val t = ShapeToken(ShapeKind.entries.random(rnd), rnd.nextInt(PALETTE_SIZE))
            if (base.none { it == t || it.shape == t.shape }) base += t
        }
        val length = (period * 2 + 1).coerceAtMost(8) + 1
        val full = List(length) { base[it % period] }
        val answer = full.last()
        val options = mutableListOf(answer)
        // Складні дистрактори: та сама форма іншого кольору або той самий колір іншої форми
        val candidates = buildList {
            addAll(base.filter { it != answer })
            if (level >= 3f) {
                add(answer.copy(colorIndex = (answer.colorIndex + 1 + rnd.nextInt(PALETTE_SIZE - 1)) % PALETTE_SIZE))
                add(answer.copy(shape = ShapeKind.entries.filter { it != answer.shape }.random(rnd)))
            }
            repeat(6) { add(ShapeToken(ShapeKind.entries.random(rnd), rnd.nextInt(PALETTE_SIZE))) }
        }.shuffled(rnd)
        for (c in candidates) {
            if (options.size == 4) break
            if (options.none { it == c }) options += c
        }
        val shuffled = options.shuffled(rnd)
        return LogicPuzzle.Pattern(full.dropLast(1), shuffled, shuffled.indexOf(answer))
    }

    fun memory(level: Float, rnd: Random = Random.Default): LogicPuzzle.Memory {
        val grid = when {
            level < 2.5f -> 3
            level < 4.25f -> 4
            else -> 5
        }
        val count = (2 + level.roundToInt()).coerceIn(3, minOf(7, grid * grid - 2))
        val targets = (0 until grid * grid).shuffled(rnd).take(count).toSet()
        val showMs = (2200 - level * 150).toLong().coerceAtLeast(1300)
        return LogicPuzzle.Memory(grid, targets, showMs)
    }

    fun sequence(level: Float, rnd: Random = Random.Default): LogicPuzzle.NumberSequence {
        val l = level.roundToInt().coerceIn(1, 5)
        val (terms, rule) = when (l) {
            1 -> {
                val start = rnd.nextInt(1, 10); val d = rnd.nextInt(2, 6)
                List(6) { start + it * d } to "Кожне наступне число більше на $d"
            }
            2 -> if (rnd.nextBoolean()) {
                val start = rnd.nextInt(60, 90); val d = rnd.nextInt(3, 9)
                List(6) { start - it * d } to "Кожне наступне число менше на $d"
            } else {
                val start = rnd.nextInt(1, 4)
                List(6) { start * (1 shl it) } to "Кожне наступне число вдвічі більше"
            }
            3 -> when (rnd.nextInt(3)) {
                0 -> { val s = rnd.nextInt(1, 4); List(6) { (s + it) * (s + it) } to "Квадрати послідовних чисел" }
                1 -> {
                    val start = rnd.nextInt(1, 10); val a = rnd.nextInt(2, 6); val b = rnd.nextInt(6, 11)
                    var v = start
                    List(6) { i -> if (i == 0) v else { v += if (i % 2 == 1) a else b; v } } to "Почергово додаємо $a і $b"
                }
                else -> { val s = rnd.nextInt(1, 3); List(6) { s * pow(3, it) } to "Кожне наступне число втричі більше" }
            }
            4 -> when (rnd.nextInt(3)) {
                0 -> {
                    val a = rnd.nextInt(1, 4); val b = rnd.nextInt(2, 5)
                    val list = mutableListOf(a, b)
                    while (list.size < 6) list += list[list.size - 1] + list[list.size - 2]
                    list to "Кожне число — сума двох попередніх"
                }
                1 -> {
                    val start = rnd.nextInt(1, 10)
                    var v = start
                    List(6) { i -> if (i == 0) v else { v += i; v } } to "Різниця щоразу зростає на 1"
                }
                else -> { val s = rnd.nextInt(1, 4); List(6) { (s + it) * (s + it) + 1 } to "n² + 1 для послідовних n" }
            }
            else -> when (rnd.nextInt(3)) {
                0 -> { val s = rnd.nextInt(1, 3); List(6) { pow(s + it, 3) } to "Куби послідовних чисел" }
                1 -> {
                    val start = rnd.nextInt(1, 4)
                    var v = start
                    List(6) { i -> if (i == 0) v else { v = v * 2 + 1; v } } to "Кожне число = попереднє × 2 + 1"
                }
                else -> {
                    val primes = listOf(2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37)
                    val off = rnd.nextInt(0, 6)
                    primes.subList(off, off + 6) to "Послідовні прості числа"
                }
            }
        }
        val answer = terms.last()
        val diff = (terms[5] - terms[4]).let { if (it == 0) 1 else kotlin.math.abs(it) }
        val opts = mutableSetOf(answer)
        val distractors = listOf(answer + 1, answer - 1, answer + 2, answer - 2, terms[4] + diff / 2 + 1, answer + diff, answer - diff / 2 - 1, answer + 3)
            .filter { it > 0 && it != answer }.shuffled(rnd)
        for (d in distractors) {
            if (opts.size == 4) break
            opts += d
        }
        var extra = answer + 4
        while (opts.size < 4) { opts += extra; extra++ }
        val options = opts.toList().shuffled(rnd)
        return LogicPuzzle.NumberSequence(terms.dropLast(1), options, options.indexOf(answer), rule)
    }

    private fun pow(base: Int, exp: Int): Int {
        var r = 1
        repeat(exp) { r *= base }
        return r
    }

    // ---------------- Trivia
    fun triviaCount(level: Float): Int = when {
        level < 2.5f -> 3
        level < 4f -> 4
        else -> 5
    }

    fun triviaSecondsPerQuestion(level: Float): Int = (20 - (level * 2f).roundToInt()).coerceIn(9, 18)

    fun trivia(level: Float, recent: Set<Int>, rnd: Random = Random.Default): List<TriviaItem> {
        val targetDifficulty = ceil(level / MAX_LEVEL_F * 3f).toInt().coerceIn(1, 3)
        val bank = TriviaBank.questions.withIndex().toList()
        val fresh = bank.filter { it.index !in recent }.ifEmpty { bank }
        val ranked = fresh.shuffled(rnd).sortedBy { kotlin.math.abs(it.value.difficulty - targetDifficulty) }
        return ranked.take(triviaCount(level)).shuffled(rnd).map { (idx, q) ->
            val correct = q.options[q.correctIndex]
            val options = q.options.shuffled(rnd)
            TriviaItem(idx, q, options, options.indexOf(correct))
        }
    }

    // ---------------- Physical
    fun exercisePlan(type: ExerciseType, durationSec: Int, level: Float, rnd: Random = Random.Default): ExercisePlan {
        val steps = when (type) {
            ExerciseType.BREATHING -> listOf(
                ExerciseStep("Дихання «квадрат»", "Дихайте за рухом точки по сторонах квадрата", durationSec, 0)
            )
            ExerciseType.EYES -> {
                val all = listOf(
                    ExerciseStep("Вісімка", "Стежте очима за точкою, не рухаючи головою", 0, 0),
                    ExerciseStep("Ліворуч — праворуч", "Переводьте погляд за точкою з боку в бік", 0, 1),
                    ExerciseStep("Вгору — вниз", "Ведіть погляд за точкою вертикально", 0, 2),
                    ExerciseStep("По колу", "Обводьте очима коло за точкою", 0, 3),
                    ExerciseStep("Погляд удалину", "Подивіться на найвіддаленіший предмет у кімнаті", 0, 4),
                )
                distribute(all.take(if (durationSec < 30) 3 else if (durationSec < 45) 4 else 5), durationSec)
            }
            ExerciseType.STRETCH -> {
                val all = listOf(
                    ExerciseStep("Нахили голови", "Повільно нахиляйте голову до плечей", 0, 0),
                    ExerciseStep("Плечі", "Піднімайте плечі до вух і опускайте", 0, 1),
                    ExerciseStep("Потягування", "Підніміть руки вгору й потягніться", 0, 2),
                    ExerciseStep("Нахили в сторони", "Плавно нахиляйте корпус ліворуч і праворуч", 0, 3),
                )
                distribute(all.take(if (durationSec < 30) 2 else if (durationSec < 45) 3 else 4), durationSec)
            }
        }
        val checks = when {
            durationSec < 25 -> 2
            level >= 3f -> 4
            else -> 3
        }
        val slot = (durationSec - 4).toFloat() / checks
        val times = List(checks) { i ->
            (3 + i * slot + rnd.nextFloat() * (slot - 2f).coerceAtLeast(0.5f)).toInt().coerceAtMost(durationSec - 2)
        }.distinct()
        val window = (4200 - level * 400).toLong().coerceIn(2000, 4000)
        return ExercisePlan(type, durationSec, steps, times, window)
    }

    private fun distribute(steps: List<ExerciseStep>, total: Int): List<ExerciseStep> {
        val base = total / steps.size
        val rest = total - base * steps.size
        return steps.mapIndexed { i, s -> s.copy(durationSec = base + if (i < rest) 1 else 0) }
    }

    const val PALETTE_SIZE = 5
    private const val MAX_LEVEL_F = 5f
}

