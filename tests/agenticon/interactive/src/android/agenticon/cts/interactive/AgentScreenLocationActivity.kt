/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.agenticon.cts.interactive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.view.View

/**
 * Activity to draw a box around the screen location of the agent icon.
 */
class AgentScreenLocationActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        updateBounds(intent)
    }

    private fun updateBounds(intent: Intent) {
        val agentIconLocationBounds =
            intent.sourceBounds ?: intent.getParcelableExtra(EXTRA_BOUNDS, Rect::class.java)
        setContentView(BoxDrawingView(this, agentIconLocationBounds))
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
    }

    private class BoxDrawingView(context: Context, private val bounds: Rect?) : View(context) {
        init {
            setWillNotDraw(false)
            setBackgroundColor(Color.GRAY)
        }

        private val paint = Paint().apply {
            color = Color.RED
            style = Paint.Style.STROKE
            strokeWidth = 8f
            isAntiAlias = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            bounds?.let {
                val location = IntArray(2)
                getLocationOnScreen(location)
                val xOffset = location[0].toFloat()
                val yOffset = location[1].toFloat()
                canvas.drawRect(
                    it.left - xOffset,
                    it.top - yOffset,
                    it.right - xOffset,
                    it.bottom - yOffset,
                    paint
                )
            }
        }
    }

    companion object {
        const val EXTRA_BOUNDS = "extra_bounds"
        var instance: AgentScreenLocationActivity? = null
    }
}
