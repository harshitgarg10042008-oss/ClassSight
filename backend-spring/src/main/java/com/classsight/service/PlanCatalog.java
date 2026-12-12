package com.classsight.service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

@Component
public class PlanCatalog {
    public record PlanDefinition(String key, String name, String description, List<String> features,
                                 Map<String, Integer> limits, Map<String, Object> prices) {
        public boolean hasFeature(String feature) {
            return features.contains(feature);
        }
    }

    private final Map<String, String> featureCatalog;
    private final Map<String, PlanDefinition> plans;
    private final Map<String, Object> publicDocument;

    @SuppressWarnings("unchecked")
    public PlanCatalog() {
        try (InputStream input = new ClassPathResource("plans.yml").getInputStream()) {
            Map<String, Object> parsed = new Yaml().load(input);
            this.publicDocument = Collections.unmodifiableMap(parsed);
            Map<String, Object> rawFeatures = (Map<String, Object>) parsed.get("featureCatalog");
            Map<String, String> featureNames = new LinkedHashMap<>();
            rawFeatures.forEach((key, value) -> featureNames.put(key, String.valueOf(value)));
            this.featureCatalog = Collections.unmodifiableMap(featureNames);

            Map<String, Object> rawPlans = (Map<String, Object>) parsed.get("plans");
            Map<String, PlanDefinition> definitions = new LinkedHashMap<>();
            rawPlans.forEach((key, value) -> {
                Map<String, Object> plan = (Map<String, Object>) value;
                Map<String, Object> rawPrices = (Map<String, Object>) plan.get("prices");
                Map<String, Object> rawLimits = (Map<String, Object>) plan.get("limits");
                Map<String, Integer> limits = new LinkedHashMap<>();
                rawLimits.forEach((limit, count) ->
                        limits.put(limit, count == null ? null : ((Number) count).intValue()));
                definitions.put(key, new PlanDefinition(
                        key,
                        String.valueOf(plan.get("name")),
                        String.valueOf(plan.get("description")),
                        List.copyOf((List<String>) plan.get("features")),
                        Collections.unmodifiableMap(limits),
                        Collections.unmodifiableMap(new LinkedHashMap<>(rawPrices))));
            });
            this.plans = Collections.unmodifiableMap(definitions);
            for (PlanDefinition plan : plans.values()) {
                for (String code : plan.features()) {
                    if (!featureCatalog.containsKey(code)) {
                        throw new IllegalStateException("Plan " + plan.key() + " references unknown feature " + code);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not load canonical plans.yml", e);
        }
    }

    public PlanDefinition require(String key) {
        PlanDefinition plan = plans.get(key);
        if (plan == null) throw new IllegalArgumentException("Unknown plan");
        return plan;
    }

    public boolean hasFeature(String planKey, String feature) {
        return require(planKey).hasFeature(feature);
    }

    public Map<String, String> featureCatalog() { return featureCatalog; }
    public Map<String, PlanDefinition> plans() { return plans; }
    public Map<String, Object> publicDocument() { return publicDocument; }

    @SuppressWarnings("unchecked")
    public Map<String, Object> calculate(Map<String, Object> request) {
        String plan = String.valueOf(request.getOrDefault("plan", "essential")).toLowerCase();
        int students = Math.max(0, ((Number) request.getOrDefault("students", 100)).intValue());
        String mode = String.valueOf(request.getOrDefault("mode", "bundle")).toLowerCase();
        String term = String.valueOf(request.getOrDefault("term", "monthly")).toLowerCase();
        boolean founding = Boolean.parseBoolean(String.valueOf(request.getOrDefault("founding", false)));
        boolean publicRural = Boolean.parseBoolean(String.valueOf(request.getOrDefault("publicRural", false)));
        boolean referral = Boolean.parseBoolean(String.valueOf(request.getOrDefault("referral", false)));

        Map<String, Object> billing = (Map<String, Object>) publicDocument.get("billing");
        List<Map<String, Object>> bundles = (List<Map<String, Object>>) billing.get("bundles");
        Map<String, Object> selected = null;
        for (Map<String, Object> band : bundles) {
            int bandSize = ((Number) band.get("bandStudents")).intValue();
            if (students <= bandSize) {
                selected = band;
                break;
            }
        }
        if (selected == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("customQuote", true);
            result.put("gstPercent", billing.get("gstPercent"));
            result.put("message", "Custom quote required above 50000 students or for many campuses.");
            return result;
        }

        int bandSize = ((Number) selected.get("bandStudents")).intValue();
        BigDecimal subtotal = BigDecimal.valueOf(((Number) selected.get(plan)).longValue());
        if ("flexible".equals(mode)) {
            BigDecimal perStudent = subtotal.divide(BigDecimal.valueOf(bandSize), 6, RoundingMode.HALF_UP);
            subtotal = perStudent.multiply(BigDecimal.valueOf(students)).multiply(new BigDecimal("1.25"));
        }

        Map<String, Object> terms = (Map<String, Object>) billing.get("terms");
        double termDiscount = switch (term) {
            case "quarterly" -> ((Number) terms.get("quarterlyDiscountPercent")).doubleValue();
            case "semester" -> ((Number) terms.get("semesterDiscountPercent")).doubleValue();
            case "yearly" -> ((Number) terms.get("yearlyDiscountPercent")).doubleValue();
            default -> 0d;
        };
        subtotal = subtotal.multiply(BigDecimal.valueOf(100d - termDiscount).divide(BigDecimal.valueOf(100d)));

        Map<String, Object> discounts = (Map<String, Object>) billing.get("discounts");
        double institutionalDiscount = 0d;
        if (founding) institutionalDiscount = ((Number) discounts.get("foundingPercent")).doubleValue();
        if (publicRural) institutionalDiscount = Math.max(institutionalDiscount,
                ((Number) discounts.get("publicRuralPercent")).doubleValue());
        institutionalDiscount = Math.min(institutionalDiscount,
                ((Number) discounts.get("publicRuralMaxPercent")).doubleValue());
        subtotal = subtotal.multiply(BigDecimal.valueOf(100d - institutionalDiscount).divide(BigDecimal.valueOf(100d)));
        if (referral) {
            subtotal = subtotal.multiply(new BigDecimal("0.50"));
        }

        BigDecimal monthly = subtotal.setScale(0, RoundingMode.HALF_UP);
        BigDecimal gst = monthly.multiply(BigDecimal.valueOf(((Number) billing.get("gstPercent")).longValue()))
                .divide(BigDecimal.valueOf(100d), 0, RoundingMode.HALF_UP);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customQuote", false);
        result.put("plan", plan);
        result.put("students", students);
        result.put("mode", mode);
        result.put("term", term);
        result.put("subtotalRupees", monthly);
        result.put("gstRupees", gst);
        result.put("totalRupees", monthly.add(gst));
        result.put("gstPercent", billing.get("gstPercent"));
        return result;
    }
}
