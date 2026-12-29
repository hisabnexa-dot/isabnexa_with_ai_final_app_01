package com.example

import com.example.core.model.ProductDto
import com.example.core.model.StockMovementDto
import com.example.core.util.ProductSpecUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ColorStockParsingTest {

    @Test
    fun `parses wrapped parentheses and leading web labels`() {
        val a = ProductSpecUtils.parseSpec("Opening stock (Black: 2, Blue: 1)")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", a.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", a.colorStock))

        val b = ProductSpecUtils.parseSpec("Added for Samsung A15 - Black: 2, Blue: 1")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", b.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", b.colorStock))

        val c = ProductSpecUtils.parseSpec("Black: 2 pcs & Blue: 1 pc")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", c.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", c.colorStock))

        val d = ProductSpecUtils.parseSpec("Web stock in (Black 2, Blue 1)")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", d.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", d.colorStock))
    }

    @Test
    fun `parses embedded json and bengali digits and aliases`() {
        val embedded = ProductSpecUtils.parseSpec("Stock: {\"Black\":2,\"Blue\":1}")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", embedded.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", embedded.colorStock))

        val bn = ProductSpecUtils.parseSpec("কালো ২ পিস, নীল ১ পিস")
        assertEquals(2, ProductSpecUtils.findColorStockQty("Black", bn.colorStock))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", bn.colorStock))
    }

    @Test
    fun `resolves color stock across bengali and english movements`() {
        val product = ProductDto(
            id = "p-1",
            businessId = "b-1",
            name = "Samsung A15",
            description = "Color: Black, Blue",
            stockQuantity = 2.0,
            sellingPrice = 20000.0
        )
        val moves = listOf(
            StockMovementDto(
                id = "m-1",
                productId = "p-1",
                movementType = "stock_in",
                quantityDelta = 3.0,
                stockAfter = 3.0,
                note = "Opening stock (কালো: 2, নীল: 1)",
                createdAt = "2026-01-01T10:00:00Z"
            ),
            StockMovementDto(
                id = "m-2",
                productId = "p-1",
                movementType = "sale",
                quantityDelta = -1.0,
                stockAfter = 2.0,
                note = "Color: Black",
                createdAt = "2026-01-02T10:00:00Z"
            )
        )
        val spec = ProductSpecUtils.parseProductSpec(product)
        val resolved = ProductSpecUtils.resolveColorStockForProduct(product, spec, moves)
        assertEquals(1, ProductSpecUtils.findColorStockQty("Black", resolved))
        assertEquals(1, ProductSpecUtils.findColorStockQty("Blue", resolved))
    }
}
