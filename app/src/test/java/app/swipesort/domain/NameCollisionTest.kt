package app.swipesort.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NameCollisionTest {
    @Test
    fun `free name is unchanged`() = assertEquals("a.jpg", NameCollision.resolve("a.jpg", setOf("b.jpg")))

    @Test
    fun `adds _1 then _2 case-insensitively`() {
        assertEquals("IMG_1_1.JPG", NameCollision.resolve("IMG_1.JPG", setOf("img_1.jpg")))
        assertEquals("a_2.jpg", NameCollision.resolve("a.jpg", setOf("a.jpg", "a_1.jpg")))
    }

    @Test
    fun `names without extension or dotfiles`() {
        assertEquals("photo_1", NameCollision.resolve("photo", setOf("photo")))
        assertEquals(".x_1", NameCollision.resolve(".x", setOf(".x")))
        assertEquals("a.b_1.png", NameCollision.resolve("a.b.png", setOf("a.b.png")))
    }
}
