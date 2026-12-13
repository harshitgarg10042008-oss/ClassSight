package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import java.util.Map;

class PlanCatalogTest {
    @Test
    void canonicalCatalogDefinesPlanFeaturesLimitsAndUnpricedBilling() {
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
        assertNull(catalog.require("essential").prices().get("monthly"));
        assertEquals("INR", catalog.publicDocument().get("currency"));
    }

    @Test
    void calculatesAllBandsDiscountsGstAndCustomQuote() {
        PlanCatalog catalog = new PlanCatalog();
        Map<String, Object> result = catalog.calculate(Map.of(
                "plan", "essential", "students", 300, "mode", "bundle",
                "term", "quarterly", "founding", true, "publicRural", true,
                "referral", false));
        assertFalse((Boolean) result.get("customQuote"));
        assertEquals(2304L, ((java.math.BigDecimal) result.get("subtotalRupees")).longValue());
        assertTrue(((java.math.BigDecimal) result.get("gstRupees")).longValue() > 0);

        Map<String, Object> custom = catalog.calculate(Map.of("plan", "advanced", "students", 50001));
        assertTrue((Boolean) custom.get("customQuote"));
    }
}
