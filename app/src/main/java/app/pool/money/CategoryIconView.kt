package app.pool.money

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Small monochrome 24dp line icon; stroke weight matches Poolaam's existing navigation glyphs. */
internal class CategoryIconView(context: Context, private val iconKey: String) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.75f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return
        val scale = side / 24f
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(scale, scale)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = canvas.drawLine(x1, y1, x2, y2, stroke)
        fun circle(x: Float, y: Float, r: Float) = canvas.drawCircle(x, y, r, stroke)
        fun oval(l: Float, t: Float, r: Float, b: Float) = canvas.drawOval(l, t, r, b, stroke)
        fun rect(l: Float, t: Float, r: Float, b: Float) = canvas.drawRoundRect(l, t, r, b, 2.2f, 2.2f, stroke)
        fun path(vararg points: Float) {
            val p = Path()
            p.moveTo(points[0], points[1])
            var i = 2
            while (i + 1 < points.size) { p.lineTo(points[i], points[i + 1]); i += 2 }
            canvas.drawPath(p, stroke)
        }
        when (iconKey) {
            "garlic" -> { path(12f,4f,8f,7f,7f,14f,12f,21f,17f,14f,16f,7f,12f,4f); path(12f,4f,11f,2f,13f,2f) }
            "onion" -> { path(12f,3f,5f,8f,4f,15f,8f,20f,12f,22f,16f,20f,20f,15f,19f,8f,12f,3f); path(12f,3f,12f,1f) }
            "pepper" -> { path(12f,7f,9f,4f,6f,6f,4f,12f,7f,19f,13f,21f,18f,16f,20f,10f,16f,7f,12f,7f); path(12f,7f,13f,3f,17f,3f) }
            "cucumber" -> { canvas.save(); canvas.rotate(-28f,12f,12f); rect(4f,8f,20f,16f); circle(8f,12f,0.5f); circle(12f,12f,0.5f); circle(16f,12f,0.5f); canvas.restore() }
            "grapes" -> { for (p in arrayOf(8f to 8f,13f to 7f,17f to 10f,7f to 13f,12f to 13f,16f to 15f,11f to 18f)) circle(p.first,p.second,2.4f); path(12f,5f,14f,2f,18f,3f) }
            "strawberry" -> { path(5f,8f,19f,8f,17f,17f,12f,22f,7f,17f,5f,8f); path(12f,8f,8f,4f,12f,6f,16f,4f,12f,8f); circle(9f,12f,0.5f); circle(15f,12f,0.5f); circle(12f,17f,0.5f) }
            "watermelon" -> { path(3f,8f,21f,8f,18f,17f,12f,21f,6f,17f,3f,8f); path(3f,8f,21f,8f); circle(9f,13f,0.6f); circle(15f,14f,0.6f); circle(12f,17f,0.6f) }
            "orange" -> { circle(12f,13f,8f); path(12f,5f,12f,2f,16f,3f,18f,6f); path(12f,5f,8f,3f,7f,5f) }
            "lemon" -> { path(4f,12f,8f,6f,16f,6f,20f,12f,16f,18f,8f,18f,4f,12f); path(4f,12f,2f,9f,2f,15f,4f,12f); path(20f,12f,22f,9f,22f,15f,20f,12f) }
            "avocado" -> { path(12f,2f,5f,10f,5f,17f,9f,22f,15f,22f,19f,17f,19f,10f,12f,2f); circle(12f,15f,3.2f) }
            "chicken" -> { path(6f,9f,10f,5f,17f,6f,20f,11f,17f,17f,10f,18f,6f,14f,6f,9f); circle(5f,7f,2f); circle(3f,5f,1f); circle(7f,4f,1f) }
            "steak" -> { path(4f,9f,8f,5f,16f,5f,21f,10f,19f,17f,13f,20f,6f,17f,4f,9f); oval(9f,9f,15f,15f) }
            "shrimp" -> { path(5f,17f,4f,12f,7f,7f,12f,5f,17f,7f,20f,12f,17f,17f,12f,19f,8f,17f,5f,17f); line(8f,8f,6f,4f); line(13f,6f,13f,3f); circle(17f,10f,0.6f) }
            "rice" -> { path(4f,14f,7f,18f,17f,18f,20f,14f); path(5f,13f,7f,8f,10f,11f,12f,6f,14f,11f,17f,8f,19f,13f); line(7f,21f,17f,21f) }
            "pasta" -> { path(4f,6f,8f,18f,12f,6f,16f,18f,20f,6f); path(4f,6f,8f,18f,12f,6f); path(16f,18f,20f,6f) }
            "soup" -> { path(3f,11f,21f,11f,19f,19f,5f,19f,3f,11f); path(5f,11f,7f,6f,9f,11f,12f,5f,15f,11f,17f,6f,19f,11f); line(7f,22f,17f,22f) }
            "honey" -> { path(8f,3f,16f,3f,16f,7f,19f,10f,17f,21f,7f,21f,5f,10f,8f,7f,8f,3f); line(8f,12f,16f,12f); path(10f,15f,12f,17f,14f,15f) }
            "donut" -> { circle(12f,12f,9f); circle(12f,12f,3f); path(6f,7f,9f,6f,11f,7f); path(15f,17f,18f,16f) }
            "cupcake" -> { path(5f,10f,19f,10f,17f,21f,7f,21f,5f,10f); path(6f,10f,6f,7f,9f,5f,12f,6f,15f,4f,18f,7f,18f,10f); line(12f,6f,12f,3f) }
            "popcorn" -> { path(5f,9f,19f,9f,17f,21f,7f,21f,5f,9f); circle(7f,6f,3f); circle(12f,5f,3f); circle(17f,6f,3f); line(9f,13f,10f,17f); line(15f,13f,14f,17f) }
            "juice" -> { path(7f,5f,17f,5f,16f,21f,8f,21f,7f,5f); line(8f,12f,16f,12f); path(13f,5f,15f,2f,18f,2f) }
            "yogurt" -> { path(6f,6f,18f,6f,17f,21f,7f,21f,6f,6f); line(6f,9f,18f,9f); path(9f,4f,12f,2f,15f,4f) }
            "butter" -> { path(4f,9f,19f,5f,21f,18f,5f,21f,4f,9f); line(5f,13f,20f,10f) }
            "bed" -> { path(3f,18f,3f,8f,7f,8f,7f,13f,20f,13f,21f,18f); line(3f,18f,3f,21f); line(21f,18f,21f,21f); path(7f,13f,7f,9f,11f,9f,11f,13f) }
            "tv" -> { rect(3f,5f,21f,18f); line(9f,21f,15f,21f); line(12f,18f,12f,21f); path(8f,2f,12f,5f,16f,2f) }
            "fridge" -> { rect(5f,2f,19f,22f); line(5f,11f,19f,11f); line(9f,6f,9f,9f); line(9f,14f,9f,18f) }
            "microwave" -> { rect(2f,5f,22f,19f); rect(5f,8f,15f,16f); circle(19f,9f,0.7f); circle(19f,13f,0.7f) }
            "door" -> { path(5f,22f,5f,3f,19f,3f,19f,22f); line(8f,6f,16f,6f); circle(15f,13f,0.7f) }
            "key" -> { circle(8f,9f,5f); circle(8f,9f,1.5f); path(12f,12f,21f,21f); line(17f,17f,20f,14f) }
            "fan" -> { circle(12f,12f,2f); path(12f,10f,9f,3f,5f,5f,8f,11f); path(14f,12f,21f,9f,20f,15f,14f,14f); path(11f,14f,9f,21f,15f,21f,13f,14f) }
            "camera" -> { rect(3f,7f,21f,20f); path(8f,7f,10f,4f,15f,4f,17f,7f); circle(12f,13f,4f) }
            "film" -> { rect(4f,3f,20f,21f); line(4f,8f,20f,8f); line(4f,16f,20f,16f); line(8f,3f,8f,8f); line(16f,3f,16f,8f); line(8f,16f,8f,21f); line(16f,16f,16f,21f) }
            "headphones" -> { path(4f,13f,4f,10f,7f,4f,12f,2f,17f,4f,20f,10f,20f,13f); rect(3f,12f,7f,19f); rect(17f,12f,21f,19f) }
            "guitar" -> { path(10f,10f,7f,8f,4f,11f,5f,16f,9f,18f,12f,15f,14f,12f,18f,11f,20f,7f,17f,4f,14f,7f,13f,10f); line(13f,10f,20f,3f); circle(9f,13f,1.5f) }
            "ball" -> { circle(12f,12f,9f); path(12f,3f,8f,8f,9f,14f,14f,17f,18f,14f,21f,12f); path(8f,8f,3f,9f); path(14f,17f,13f,21f) }
            "mountain" -> { path(2f,20f,9f,6f,13f,13f,16f,9f,22f,20f,2f,20f); path(7f,10f,9f,13f,11f,10f); path(14f,12f,16f,15f,18f,12f) }
            "tent" -> { path(3f,20f,12f,4f,21f,20f,3f,20f); path(9f,20f,12f,13f,15f,20f); line(12f,4f,12f,20f) }
            "piggy-bank" -> { oval(3f,7f,21f,19f); path(7f,18f,7f,21f); path(17f,18f,17f,21f); path(21f,11f,23f,9f,23f,14f,21f,13f); line(9f,7f,9f,5f); line(14f,7f,14f,5f); circle(17f,11f,0.7f) }
            "calculator" -> { rect(5f,2f,19f,22f); rect(8f,5f,16f,10f); circle(9f,14f,0.7f); circle(15f,14f,0.7f); circle(9f,18f,0.7f); circle(15f,18f,0.7f) }
            "landmark" -> { path(2f,8f,12f,3f,22f,8f,2f,8f); line(4f,20f,20f,20f); line(3f,22f,21f,22f); line(6f,9f,6f,19f); line(12f,9f,12f,19f); line(18f,9f,18f,19f) }
            "bread" -> { path(3f,10f,4f,7f,8f,5f,16f,5f,20f,8f,21f,11f,21f,19f,3f,19f,3f,10f); line(8f,8f,8f,11f); line(13f,7f,13f,10f) }
            "tomato" -> { circle(12f,13f,8f); path(12f,5f,10f,2f,13f,4f,16f,2f,15f,6f); path(12f,6f,8f,5f,9f,8f,12f,6f,15f,8f,16f,5f,12f,6f) }
            "sausage" -> { canvas.save(); canvas.rotate(-35f,12f,12f); rect(3f,8f,21f,16f); line(6f,8f,6f,16f); line(18f,8f,18f,16f); canvas.restore() }
            "cookie" -> { circle(12f,12f,9f); circle(8f,8f,1f); circle(15f,7f,1f); circle(10f,15f,1f); circle(16f,15f,1f); circle(7f,12f,0.7f) }
            "soda" -> { path(8f,3f,16f,3f,15f,6f,18f,10f,18f,21f,6f,21f,6f,10f,9f,6f,8f,3f); line(8f,12f,16f,12f); line(12f,7f,12f,10f) }
            "bottle" -> { path(9f,3f,15f,3f,15f,7f,17f,9f,17f,21f,7f,21f,7f,9f,9f,7f,9f,3f); line(8f,13f,16f,13f) }
            "apple" -> { path(12f,8f,8f,5f,4f,8f,4f,15f,8f,20f,12f,18f,16f,20f,20f,15f,20f,8f,16f,5f,12f,8f); path(12f,7f,12f,3f,16f,2f) }
            "banana" -> { path(4f,5f,7f,7f,11f,14f,17f,16f,21f,15f,19f,19f,13f,20f,7f,14f,3f,8f,4f,5f); line(4f,5f,7f,4f) }
            "carrot" -> { path(5f,8f,19f,19f,16f,22f,3f,10f,5f,8f); path(5f,8f,3f,4f,8f,6f); path(7f,10f,11f,13f); path(10f,13f,13f,16f) }
            "fish" -> { path(3f,12f,8f,7f,16f,7f,21f,12f,16f,17f,8f,17f,3f,12f); path(3f,12f,1f,8f,1f,16f,3f,12f); circle(16f,10f,0.7f) }
            "egg" -> { oval(5f,3f,19f,21f); circle(12f,13f,3f) }
            "cheese" -> { path(3f,8f,20f,4f,20f,20f,3f,20f,3f,8f); circle(8f,13f,1.4f); circle(15f,10f,1f); circle(14f,17f,1.2f) }
            "cake" -> { path(4f,11f,20f,11f,20f,20f,4f,20f,4f,11f); path(4f,11f,8f,8f,12f,11f,16f,8f,20f,11f); line(12f,8f,12f,4f); path(10f,4f,12f,2f,14f,4f) }
            "ice-cream" -> { path(5f,10f,12f,22f,19f,10f,5f,10f); path(5f,10f,5f,7f,8f,4f,12f,5f,15f,3f,19f,7f,19f,10f); line(9f,14f,11f,17f) }
            "burger" -> { path(3f,11f,5f,6f,12f,4f,19f,6f,21f,11f,3f,11f); line(3f,14f,21f,14f); path(4f,17f,20f,17f,19f,20f,5f,20f,4f,17f); line(7f,13f,9f,13f); line(14f,13f,17f,13f) }
            "pizza" -> { path(3f,5f,21f,5f,12f,22f,3f,5f); circle(9f,9f,1.1f); circle(15f,9f,1.1f); circle(12f,15f,1.1f) }
            "fries" -> { path(5f,9f,19f,9f,17f,21f,7f,21f,5f,9f); line(7f,9f,6f,3f); line(11f,9f,11f,2f); line(15f,9f,16f,3f); line(19f,9f,20f,4f) }
            "milk" -> { path(8f,3f,16f,3f,18f,7f,18f,21f,6f,21f,6f,7f,8f,3f); line(7f,8f,17f,8f); path(9f,13f,12f,11f,15f,13f) }
            "tea" -> { path(4f,9f,18f,9f,17f,19f,6f,19f,4f,9f); path(18f,11f,21f,11f,21f,16f,18f,16f); path(8f,6f,7f,3f,9f,2f); path(13f,6f,12f,3f,14f,2f) }
            "basket" -> { path(4f,10f,20f,10f,18f,21f,6f,21f,4f,10f); path(7f,10f,12f,3f,17f,10f); line(9f,13f,9f,18f); line(15f,13f,15f,18f) }
            "motorcycle" -> { circle(6f,17f,3f); circle(19f,17f,3f); path(6f,17f,10f,11f,15f,11f,19f,17f); line(10f,11f,8f,7f); line(8f,7f,13f,7f); line(15f,11f,17f,8f) }
            "utensils" -> { line(6f,3f,6f,10f); line(3.5f,3f,3.5f,7f); line(8.5f,3f,8.5f,7f); line(3.5f,7f,8.5f,7f); line(6f,10f,6f,21f); oval(14f,3f,20f,10f); line(17f,10f,17f,21f) }
            "coffee" -> { rect(4f,7f,18f,19f); path(18f,9f,21f,9f,21f,15f,18f,15f); line(7f,4f,7f,5f); line(11f,3f,11f,5f); line(15f,4f,15f,5f) }
            "sandwich" -> { path(3f,10f,12f,4f,21f,10f,19f,18f,5f,18f,3f,10f); line(5f,13f,19f,13f) }
            "car-front" -> { path(4f,17f,5f,10f,8f,6f,16f,6f,19f,10f,20f,17f,4f,17f); line(5f,11f,19f,11f); circle(7f,18f,1.3f); circle(17f,18f,1.3f) }
            "bus" -> { rect(4f,3f,20f,20f); line(4f,12f,20f,12f); rect(6f,6f,11f,10f); rect(13f,6f,18f,10f); circle(8f,19f,1f); circle(16f,19f,1f) }
            "train-front" -> { rect(5f,3f,19f,19f); rect(7f,6f,17f,12f); line(8f,19f,5f,22f); line(16f,19f,19f,22f); circle(9f,15f,0.8f); circle(15f,15f,0.8f) }
            "plane" -> { path(3f,13f,21f,4f,16f,21f,12f,14f,3f,13f); line(12f,14f,11f,21f) }
            "bike" -> { circle(6f,17f,4f); circle(18f,17f,4f); path(6f,17f,10f,9f,14f,17f,6f,17f); line(10f,9f,16f,9f); line(14f,17f,18f,17f) }
            "fuel" -> { rect(4f,3f,15f,21f); rect(6f,6f,13f,11f); path(15f,7f,18f,7f,20f,10f,20f,18f,18f,19f,16f,17f) }
            "house" -> { path(3f,11f,12f,4f,21f,11f); path(5f,10f,5f,21f,19f,21f,19f,10f); rect(10f,14f,14f,21f) }
            "sofa" -> { path(4f,12f,4f,9f,7f,9f,7f,12f,17f,12f,17f,9f,20f,9f,20f,12f); rect(3f,12f,21f,19f); line(5f,19f,5f,22f); line(19f,19f,19f,22f) }
            "lamp" -> { path(7f,11f,17f,11f,20f,16f,4f,16f,7f,11f); line(12f,16f,12f,21f); line(8f,21f,16f,21f); line(12f,3f,12f,7f) }
            "washing-machine" -> { rect(4f,3f,20f,21f); circle(12f,13f,5f); circle(7f,6f,0.6f); circle(10f,6f,0.6f) }
            "lightbulb" -> { circle(12f,10f,7f); path(8f,15f,9f,18f,15f,18f,16f,15f); line(9f,21f,15f,21f) }
            "receipt" -> { path(6f,3f,18f,3f,18f,21f,15f,19f,12f,21f,9f,19f,6f,21f,6f,3f); line(9f,8f,15f,8f); line(9f,12f,15f,12f); line(9f,16f,13f,16f) }
            "wifi" -> { path(3f,9f,6f,6f,12f,4f,18f,6f,21f,9f); path(7f,13f,10f,11f,14f,11f,17f,13f); path(10f,17f,12f,16f,14f,17f); circle(12f,20f,0.6f) }
            "shopping-bag" -> { rect(4f,8f,20f,21f); path(8f,9f,8f,6f,10f,3f,14f,3f,16f,6f,16f,9f) }
            "shopping-cart" -> { path(3f,4f,6f,4f,9f,17f,19f,17f,21f,8f,7f,8f); circle(10f,21f,1f); circle(18f,21f,1f) }
            "shirt" -> { path(8f,4f,4f,7f,2f,12f,7f,14f,8f,11f,8f,21f,16f,21f,16f,11f,17f,14f,22f,12f,20f,7f,16f,4f,14f,7f,10f,7f,8f,4f) }
            "footprints" -> { oval(4f,12f,10f,21f); oval(14f,3f,20f,12f); circle(6f,8f,1.3f); circle(17f,16f,1.3f) }
            "watch" -> { rect(7f,7f,17f,17f); path(9f,7f,10f,3f,14f,3f,15f,7f); path(9f,17f,10f,21f,14f,21f,15f,17f); line(12f,9f,12f,12f); line(12f,12f,14f,14f) }
            "gift" -> { rect(3f,9f,21f,21f); rect(2f,6f,22f,10f); line(12f,6f,12f,21f); path(12f,6f,8f,6f,5f,4f,7f,2f,11f,4f,12f,6f); path(12f,6f,16f,6f,19f,4f,17f,2f,13f,4f,12f,6f) }
            "heart-pulse" -> { path(12f,20f,4f,12f,3f,8f,5f,5f,9f,5f,12f,9f,15f,5f,19f,5f,21f,8f,20f,12f,12f,20f); path(4f,12f,9f,12f,11f,9f,13f,15f,15f,12f,20f,12f) }
            "pill" -> { canvas.save(); canvas.rotate(-42f,12f,12f); rect(5f,7f,19f,17f); line(12f,7f,12f,17f); canvas.restore() }
            "stethoscope" -> { path(5f,4f,5f,10f,7f,13f,10f,13f,12f,10f,12f,4f); path(15f,4f,15f,10f,17f,13f,20f,13f,20f,17f); circle(20f,19f,2f); line(10f,13f,10f,17f) }
            "dumbbell" -> { line(4f,9f,4f,15f); line(7f,7f,7f,17f); line(7f,12f,17f,12f); line(17f,7f,17f,17f); line(20f,9f,20f,15f) }
            "gamepad-2" -> { path(7f,9f,17f,9f,21f,14f,20f,19f,16f,19f,14f,16f,10f,16f,8f,19f,4f,19f,3f,14f,7f,9f); line(7f,12f,7f,16f); line(5f,14f,9f,14f); circle(16f,13f,0.8f); circle(18f,15f,0.8f) }
            "ticket" -> { path(4f,6f,20f,6f,20f,10f,18f,12f,20f,14f,20f,18f,4f,18f,4f,14f,6f,12f,4f,10f,4f,6f); line(12f,7f,12f,17f) }
            "music" -> { path(10f,18f,10f,5f,20f,3f,20f,16f); circle(7f,19f,3f); circle(17f,17f,3f) }
            "book-open" -> { path(12f,7f,9f,5f,3f,5f,3f,19f,9f,19f,12f,21f,12f,7f); path(12f,7f,15f,5f,21f,5f,21f,19f,15f,19f,12f,21f) }
            "graduation-cap" -> { path(2f,9f,12f,4f,22f,9f,12f,14f,2f,9f); path(6f,12f,6f,17f,12f,20f,18f,17f,18f,12f); line(22f,9f,22f,16f) }
            "laptop" -> { rect(5f,4f,19f,16f); path(3f,20f,21f,20f,19f,17f,5f,17f,3f,20f) }
            "smartphone" -> { rect(7f,2f,17f,22f); line(10f,5f,14f,5f); circle(12f,19f,0.7f) }
            "briefcase-business" -> { rect(3f,8f,21f,20f); path(9f,8f,9f,4f,15f,4f,15f,8f); line(3f,13f,21f,13f); rect(10f,12f,14f,15f) }
            "wallet" -> { rect(3f,6f,21f,20f); path(3f,8f,6f,4f,19f,4f); rect(14f,11f,22f,16f); circle(17f,13.5f,0.6f) }
            "banknote" -> { rect(2f,5f,22f,19f); circle(12f,12f,4f); circle(5f,8f,0.7f); circle(19f,16f,0.7f) }
            "coins" -> { oval(4f,5f,18f,11f); path(4f,8f,4f,15f,11f,18f,18f,15f,18f,8f); oval(8f,13f,21f,19f); path(8f,16f,8f,20f,15f,22f,21f,20f) }
            "credit-card" -> { rect(2f,5f,22f,19f); line(2f,10f,22f,10f); line(6f,15f,11f,15f) }
            "hand-coins" -> { path(3f,16f,8f,12f,13f,12f,17f,15f,21f,15f,18f,19f,9f,19f,4f,21f); circle(14f,7f,3f); line(14f,4f,14f,10f) }
            "chart-no-axes-combined" -> { line(4f,20f,4f,4f); line(4f,20f,21f,20f); path(7f,15f,11f,11f,14f,14f,20f,7f) }
            "baby" -> { circle(12f,12f,8f); circle(9f,10f,0.6f); circle(15f,10f,0.6f); path(9f,15f,12f,17f,15f,15f); line(12f,4f,12f,2f) }
            "paw-print" -> { oval(7f,11f,17f,20f); circle(5f,8f,2f); circle(10f,5f,2f); circle(16f,5f,2f); circle(20f,9f,2f) }
            "scissors" -> { circle(6f,17f,3f); circle(6f,7f,3f); path(8f,9f,20f,20f); path(8f,15f,20f,4f) }
            "wrench" -> { path(7f,5f,11f,9f,17f,3f,21f,7f,15f,13f,19f,17f,17f,19f,13f,15f,7f,21f,4f,18f,10f,12f,6f,8f,7f,5f) }
            "hammer" -> { path(4f,7f,8f,3f,15f,10f,11f,14f,4f,7f); line(10f,13f,19f,22f) }
            "sprout" -> { path(12f,21f,12f,11f,8f,7f); path(12f,14f,17f,9f); path(8f,7f,4f,4f,4f,10f,8f,11f); path(17f,9f,21f,5f,21f,11f,17f,13f) }
            "flower-2" -> { circle(12f,12f,3f); circle(12f,5f,3f); circle(18f,9f,3f); circle(16f,17f,3f); circle(8f,17f,3f); circle(6f,9f,3f) }
            "sun" -> { circle(12f,12f,5f); for (a in 0..7) { val angle = a * Math.PI / 4.0; val x = kotlin.math.cos(angle).toFloat(); val y = kotlin.math.sin(angle).toFloat(); line(12f+x*8f,12f+y*8f,12f+x*10f,12f+y*10f) } }
            "cloud" -> { path(6f,18f,4f,17f,4f,13f,7f,11f,10f,12f,12f,8f,17f,8f,19f,12f,21f,14f,20f,18f,6f,18f) }
            "umbrella" -> { path(3f,12f,5f,7f,12f,4f,19f,7f,21f,12f,17f,10f,12f,12f,7f,10f,3f,12f); path(12f,12f,12f,19f,15f,20f) }
            "map-pin" -> { path(12f,22f,5f,13f,4f,8f,7f,4f,12f,3f,17f,4f,20f,8f,19f,13f,12f,22f); circle(12f,9f,2f) }
            "globe" -> { circle(12f,12f,9f); oval(8f,3f,16f,21f); line(3f,12f,21f,12f); path(5f,6f,12f,8f,19f,6f); path(5f,18f,12f,16f,19f,18f) }
            "calendar-days" -> { rect(3f,5f,21f,21f); line(3f,9f,21f,9f); line(8f,3f,8f,7f); line(16f,3f,16f,7f); circle(8f,13f,0.6f); circle(13f,13f,0.6f); circle(17f,17f,0.6f) }
            "clock" -> { circle(12f,12f,9f); line(12f,6f,12f,12f); line(12f,12f,17f,15f) }
            "package" -> { path(3f,8f,12f,3f,21f,8f,12f,13f,3f,8f); path(3f,8f,3f,18f,12f,22f,21f,18f,21f,8f); line(12f,13f,12f,22f) }
            "boxes" -> { rect(3f,4f,11f,12f); rect(13f,4f,21f,12f); rect(8f,14f,16f,22f) }
            "shapes" -> { circle(8f,8f,4f); rect(13f,4f,21f,12f); path(5f,20f,10f,13f,15f,20f,5f,20f) }
            "plus" -> { line(12f,4f,12f,20f); line(4f,12f,20f,12f) }
            "sparkles" -> { path(8f,3f,9f,8f,14f,9f,9f,10f,8f,15f,7f,10f,2f,9f,7f,8f,8f,3f); path(18f,13f,19f,16f,22f,17f,19f,18f,18f,21f,17f,18f,14f,17f,17f,16f,18f,13f) }
            else -> { circle(5f,12f,1f); circle(12f,12f,1f); circle(19f,12f,1f) }
        }
        canvas.restore()
    }
}


/** Shared monochrome marker for transactions that have explicit split allocations. */
internal class SplitTransactionIconView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return
        val scale = side / 24f
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(scale, scale)
        canvas.drawLine(3f, 12f, 9f, 12f, paint)
        canvas.drawLine(9f, 12f, 17f, 5f, paint)
        canvas.drawLine(9f, 12f, 17f, 19f, paint)
        canvas.drawLine(13f, 5f, 17f, 5f, paint)
        canvas.drawLine(17f, 5f, 17f, 9f, paint)
        canvas.drawLine(13f, 19f, 17f, 19f, paint)
        canvas.drawLine(17f, 15f, 17f, 19f, paint)
        canvas.restore()
    }
}
