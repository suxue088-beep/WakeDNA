package com.wakedna.alarm

import com.wakedna.alarm.domain.Direction2048
import com.wakedna.alarm.domain.Game2048Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Game2048EngineTest {

    @Test
    fun initialBoardHasTwoTiles() {
        val engine = Game2048Engine(Random(42))
        assertEquals(2, engine.state.tiles.size)
        assertFalse(engine.state.isGameOver)
    }

    @Test
    fun doublePairMergesOncePerMove() {
        val engine = Game2048Engine(Random(7))
        engine.loadGrid(
            arrayOf(
                intArrayOf(2, 2, 2, 2),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0)
            )
        )

        val moved = engine.move(Direction2048.LEFT)
        assertTrue(moved)
        val grid = engine.state.toGrid()
        assertEquals(4, grid[0][0])
        assertEquals(4, grid[0][1])
        assertEquals(8, engine.state.score)
    }

    @Test
    fun mergedTileDoesNotChainMergeSameTurn() {
        val engine = Game2048Engine(Random(11))
        engine.loadGrid(
            arrayOf(
                intArrayOf(2, 2, 4, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0)
            )
        )

        assertTrue(engine.move(Direction2048.LEFT))
        val grid = engine.state.toGrid()
        assertEquals(4, grid[0][0])
        assertEquals(4, grid[0][1])
    }

    @Test
    fun noOpMoveReturnsFalseAndDoesNotSpawn() {
        val engine = Game2048Engine(Random(9))
        engine.loadGrid(
            arrayOf(
                intArrayOf(2, 4, 8, 16),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0)
            )
        )

        assertFalse(engine.move(Direction2048.LEFT))
        assertEquals(4, engine.state.tiles.size)
    }

    @Test
    fun targetTileReachedDetectedAccurately() {
        val engine = Game2048Engine(Random(1))
        engine.loadGrid(
            arrayOf(
                intArrayOf(64, 64, 0, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0),
                intArrayOf(0, 0, 0, 0)
            )
        )

        assertFalse(engine.state.hasReachedTarget(128))
        engine.move(Direction2048.LEFT)
        assertTrue(engine.state.hasReachedTarget(128))
        assertFalse(engine.state.hasReachedTarget(256))
    }

    @Test
    fun fullUnmergeableBoardTriggersGameOver() {
        val engine = Game2048Engine(Random(3))
        engine.loadGrid(
            arrayOf(
                intArrayOf(2, 4, 8, 16),
                intArrayOf(32, 64, 128, 256),
                intArrayOf(2, 4, 8, 16),
                intArrayOf(32, 64, 128, 256)
            )
        )
        assertTrue(engine.state.isGameOver)
    }
}
