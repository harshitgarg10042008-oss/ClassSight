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

    /**
     * Quote calculation. Request keys: plan, students, months (1/3/6/12).
     * Legacy "term" values are accepted: monthly=1, quarterly=3, semester=6,
     * yearly=12. All discounts (founding, public/rural, referral, flexible
     * monthly) were removed — only band price x duration multiplier applies.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> calculate(Map<String, Object> request) {
        String plan = String.valueOf(request.getOrDefault("plan", "essential")).toLowerCase();
        int students = Math.max(0, ((Number) request.getOrDefault("students", 100)).intValue());
        int months = resolveMonths(request);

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
            result.put("gstEnabled", billing.get("gstEnabled"));
            result.put("message", "Custom quote required above 50000 students or for many campuses.");
            return result;
        }

        int bandSize = ((Number) selected.get("bandStudents")).intValue();
        long monthly = ((Number) selected.get(plan)).longValue();

        List<Map<String, Object>> durationList = (List<Map<String, Object>>) billing.get("durations");
        BigDecimal multiplier = BigDecimal.ONE;
        for (Map<String, Object> d : durationList) {
            if (((Number) d.get("months")).intValue() == months) {
                multiplier = new BigDecimal(String.valueOf(d.get("multiplier")));
                break;
            }
        }

        // 1 month pays the exact band price; prepaid blocks round up to the
        // next hundred and minus one (e.g. Pro 5000: 39999 / 116999 / 227999 / 431999).
        BigDecimal subtotal;
        if (months == 1) {
            subtotal = BigDecimal.valueOf(monthly);
        } else {
            BigDecimal raw = BigDecimal.valueOf(monthly)
                    .multiply(BigDecimal.valueOf(months)).multiply(multiplier);
            subtotal = raw.divide(BigDecimal.valueOf(100), 0, RoundingMode.CEILING)
                    .multiply(BigDecimal.valueOf(100)).subtract(BigDecimal.ONE)
                    .setScale(0, RoundingMode.UNNECESSARY);
        }

        boolean gstEnabled = Boolean.parseBoolean(String.valueOf(billing.getOrDefault("gstEnabled", false)));
        int gstPercent = ((Number) billing.get("gstPercent")).intValue();
        BigDecimal gst = gstEnabled
                ? subtotal.multiply(BigDecimal.valueOf(gstPercent)).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        BigDecimal monthlyEquivalent = subtotal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        BigDecimal savings = BigDecimal.valueOf(monthly).multiply(BigDecimal.valueOf(months)).subtract(subtotal);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("customQuote", false);
        result.put("plan", plan);
        result.put("students", students);
        result.put("bandStudents", bandSize);
        result.put("months", months);
        result.put("monthlyRupees", monthly);
        result.put("subtotalRupees", subtotal);
        result.put("gstRupees", gst);
        result.put("totalRupees", subtotal.add(gst));
        result.put("gstPercent", gstPercent);
        result.put("gstEnabled", gstEnabled);
        result.put("monthlyEquivalentRupees", monthlyEquivalent);
        result.put("savingsRupees", savings.max(BigDecimal.ZERO));
        return result;
    }

    private int resolveMonths(Map<String, Object> request) {
        Object raw = request.get("months");
        if (raw == null) raw = request.get("term");
        if (raw == null) return 1;
        String value = String.valueOf(raw).toLowerCase();
        return switch (value) {
            case "1", "monthly", "month" -> 1;
            case "3", "quarterly", "quarter" -> 3;
            case "6", "semester", "halfyearly" -> 6;
            case "12", "yearly", "annual", "year" -> 12;
            default -> throw new IllegalArgumentException("Unsupported billing duration: " + value);
        };
    }
}
