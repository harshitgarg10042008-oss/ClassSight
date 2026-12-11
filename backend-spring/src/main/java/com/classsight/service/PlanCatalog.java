package com.classsight.service;

import java.io.InputStream;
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
}
