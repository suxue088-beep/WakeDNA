package com.wakedna.alarm.domain

import kotlin.random.Random

enum class Direction2048 {
    UP, DOWN, LEFT, RIGHT
}

data class Tile2048(
    val id: Int,
    val value: Int,
    val row: Int,
    val col: Int,
    val isNew: Boolean = false,
    val isMerged: Boolean = false
)

data class Board2048State(
    val tiles: List<Tile2048>,
    val score: Int = 0,
    val moveCount: Int = 0,
    val isGameOver: Boolean = false
) {
    val maxTile: Int
        get() = tiles.maxOfOrNull { it.value } ?: 0

    fun hasReachedTarget(targetTile: Int): Boolean = maxTile >= targetTile

    fun toGrid(): Array<IntArray> {
        val grid = Array(4) { IntArray(4) }
        tiles.forEach { t ->
            if (t.row in 0..3 && t.col in 0..3) {
                grid[t.row][t.col] = t.value
            }
        }
        return grid
    }
}

class Game2048Engine(
    private val random: Random = Random.Default
) {
    private var nextTileId = 1

    var state: Board2048State = createInitialBoard()
        private set

    fun reset(): Board2048State {
        nextTileId = 1
        state = createInitialBoard()
        return state
    }

    /** 便于单元测试注入自定义棋盘 */
    fun loadGrid(grid: Array<IntArray>, score: Int = 0): Board2048State {
        nextTileId = 1
        val tiles = mutableListOf<Tile2048>()
        for (r in 0..3) {
            for (c in 0..3) {
                val v = grid[r][c]
                if (v > 0) {
                    tiles.add(Tile2048(id = nextTileId++, value = v, row = r, col = c))
                }
            }
        }
        state = Board2048State(
            tiles = tiles,
            score = score,
            moveCount = 0,
            isGameOver = !canMove(tiles)
        )
        return state
    }

    fun move(direction: Direction2048): Boolean {
        val grid = Array(4) { arrayOfNulls<Tile2048>(4) }
        state.tiles.forEach { t ->
            grid[t.row][t.col] = t.copy(isNew = false, isMerged = false)
        }

        val resultTiles = mutableListOf<Tile2048>()
        var moved = false
        var gainedScore = 0

        for (lineIndex in 0..3) {
            val coords = lineCoordinates(lineIndex, direction)
            val nonNullTiles = coords.mapNotNull { (r, c) -> grid[r][c] }
            val mergedLine = mutableListOf<Tile2048>()

            var i = 0
            while (i < nonNullTiles.size) {
                val current = nonNullTiles[i]
                val next = nonNullTiles.getOrNull(i + 1)
                val targetPos = coords[mergedLine.size]

                if (next != null && current.value == next.value) {
                    val newValue = current.value * 2
                    gainedScore += newValue
                    mergedLine.add(
                        Tile2048(
                            id = nextTileId++,
                            value = newValue,
                            row = targetPos.first,
                            col = targetPos.second,
                            isNew = false,
                            isMerged = true
                        )
                    )
                    moved = true
                    i += 2
                } else {
                    if (current.row != targetPos.first || current.col != targetPos.second) {
                        moved = true
                    }
                    mergedLine.add(
                        current.copy(
                            row = targetPos.first,
                            col = targetPos.second,
                            isNew = false,
                            isMerged = false
                        )
                    )
                    i += 1
                }
            }
            resultTiles.addAll(mergedLine)
        }

        if (!moved) {
            state = state.copy(isGameOver = !canMove(state.tiles))
            return false
        }

        spawnRandomTile(resultTiles)
        state = Board2048State(
            tiles = resultTiles,
            score = state.score + gainedScore,
            moveCount = state.moveCount + 1,
            isGameOver = !canMove(resultTiles)
        )
        return true
    }

    private fun createInitialBoard(): Board2048State {
        val tiles = mutableListOf<Tile2048>()
        spawnRandomTile(tiles)
        spawnRandomTile(tiles)
        return Board2048State(
            tiles = tiles,
            score = 0,
            moveCount = 0,
            isGameOver = false
        )
    }

    private fun spawnRandomTile(tiles: MutableList<Tile2048>) {
        val occupied = tiles.map { it.row to it.col }.toSet()
        val empties = buildList {
            for (r in 0..3) {
                for (c in 0..3) {
                    if ((r to c) !in occupied) add(r to c)
                }
            }
        }
        if (empties.isEmpty()) return
        val (row, col) = empties[random.nextInt(empties.size)]
        val value = if (random.nextFloat() < 0.9f) 2 else 4
        tiles.add(
            Tile2048(
                id = nextTileId++,
                value = value,
                row = row,
                col = col,
                isNew = true,
                isMerged = false
            )
        )
    }

    private fun lineCoordinates(lineIndex: Int, direction: Direction2048): List<Pair<Int, Int>> {
        return when (direction) {
            Direction2048.LEFT -> (0..3).map { col -> lineIndex to col }
            Direction2048.RIGHT -> (3 downTo 0).map { col -> lineIndex to col }
            Direction2048.UP -> (0..3).map { row -> row to lineIndex }
            Direction2048.DOWN -> (3 downTo 0).map { row -> row to lineIndex }
        }
    }

    private fun canMove(tiles: List<Tile2048>): Boolean {
        if (tiles.size < 16) return true
        val grid = Array(4) { IntArray(4) }
        tiles.forEach { grid[it.row][it.col] = it.value }
        for (r in 0..3) {
            for (c in 0..3) {
                val v = grid[r][c]
                if (r < 3 && grid[r + 1][c] == v) return true
                if (c < 3 && grid[r][c + 1] == v) return true
            }
        }
        return false
    }
}
