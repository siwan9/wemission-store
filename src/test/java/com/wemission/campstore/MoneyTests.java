package com.wemission.campstore;

import com.wemission.campstore.catalog.domain.Menu;
import com.wemission.campstore.ordering.domain.OrderLine;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MoneyTests {
    @Test void maximumPriceTimesMaximumQuantityDoesNotOverflowInt() {
        assertEquals(212_600_881_053L, new OrderLine(new Menu(1, "경계값", Integer.MAX_VALUE), 99).subtotal());
    }
    @Test void zeroPriceIsExact() {
        assertEquals(0L, new OrderLine(new Menu(1, "무료", 0), 99).subtotal());
    }
    @Test void negativePriceIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Menu(1, "오류", -1));
    }
}
