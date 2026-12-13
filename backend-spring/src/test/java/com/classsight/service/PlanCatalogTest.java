package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Map;

class PlanCatalogTest {
    @Test
    void canonicalCatalogDefinesPlanFeaturesLimitsAndPrices() {
        PlanCatalog catalog = new PlanCatalog();

        assertEquals(3, catalog.plans().size());
        assertTrue(catalog.hasFeature("essential", "FT01"));
        assertFalse(catalog.hasFeature("essential", "FT11"));
        assertFalse(catalog.hasFeature("essential", "FT29"));
        assertTrue(catalog.hasFeature("pro", "FT11"));
        assertTrue(catalog.hasFeature("pro", "FT29"));
        assertEquals(500, catalog.require("essential").limits().get("students"));
        assertEquals(10_000, catalog.require("pro").limits().get("monthlyCaptures"));
        assertNull(catalog.require("advanced").limits().get("students"));
        assertEquals(1999L, ((Number) catalog.require("essential").prices().get("monthly")).longValue());
        assertEquals("INR", catalog.publicDocument().get("currency"));
    }

    @Test
    void calculatesBandsDurationsAndCustomQuote() {
        PlanCatalog catalog = new PlanCatalog();

        // 1 month pays the exact band price.
        Map<String, Object> monthly = catalog.calculate(Map.of(
                "plan", "pro", "students", 5000, "months", 1));
        assertFalse((Boolean) monthly.get("customQuote"));
        assertEquals(39999L, ((BigDecimal) monthly.get("subtotalRupees")).longValue());

        // Prepaid blocks: ceil(monthly*months*multiplier/100)*100 - 1.
        // Pro 5000 -> 39999 / 116999 / 227999 / 431999.
        Map<String, Object> three = catalog.calculate(Map.of(
                "plan", "pro", "students", 5000, "months", 3));
        assertEquals(116999L, ((BigDecimal) three.get("subtotalRupees")).longValue());
        Map<String, Object> six = catalog.calculate(Map.of(
                "plan", "pro", "students", 5000, "months", 6));
        assertEquals(227999L, ((BigDecimal) six.get("subtotalRupees")).longValue());
        Map<String, Object> year = catalog.calculate(Map.of(
                "plan", "pro", "students", 5000, "months", 12));
        assertEquals(431999L, ((BigDecimal) year.get("subtotalRupees")).longValue());

        // GST is off until registered.
        assertEquals(0L, ((BigDecimal) year.get("gstRupees")).longValue());
        assertEquals(431999L, ((BigDecimal) year.get("totalRupees")).longValue());

        // Legacy term names still resolve.
        Map<String, Object> legacy = catalog.calculate(Map.of(
                "plan", "essential", "students", 300, "term", "yearly"));
        assertEquals(12, ((Number) legacy.get("months")).intValue());
        // Essential 300 = 2999/mo -> 2999*12*0.9 = 32389.2 -> 32400-1 = 32399.
        assertEquals(32399L, ((BigDecimal) legacy.get("subtotalRupees")).longValue());

        Map<String, Object> custom = catalog.calculate(Map.of("plan", "advanced", "students", 50001));
        assertTrue((Boolean) custom.get("customQuote"));
    }
}
