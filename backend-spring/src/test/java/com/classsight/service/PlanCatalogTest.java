package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlanCatalogTest {
    @Test
    void canonicalCatalogDefinesPlanFeaturesLimitsAndUnpricedBilling() {
        PlanCatalog catalog = new PlanCatalog();

        assertEquals(3, catalog.plans().size());
        assertTrue(catalog.hasFeature("essential", "FT01"));
        assertFalse(catalog.hasFeature("essential", "FT11"));
        assertTrue(catalog.hasFeature("pro", "FT11"));
        assertEquals(500, catalog.require("essential").limits().get("students"));
        assertEquals(10_000, catalog.require("pro").limits().get("monthlyCaptures"));
        assertNull(catalog.require("advanced").limits().get("students"));
        assertNull(catalog.require("essential").prices().get("monthly"));
        assertEquals("INR", catalog.publicDocument().get("currency"));
    }
}
