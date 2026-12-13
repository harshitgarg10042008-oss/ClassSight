package com.classsight.controller;

import com.classsight.service.ProfitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;

/** Platform-owner profit view. Real paid payments only. */
@RestController
@RequestMapping("/owner/profit")
public class OwnerProfitController {

    public record SettingsRequest(@NotNull @DecimalMin("0") BigDecimal runningCostMonthly,
                                  @NotNull @DecimalMin("0") BigDecimal feePct,
                                  @NotNull @DecimalMin("0") BigDecimal feeGstPct) {}

    private final ProfitService profit;

    public OwnerProfitController(ProfitService profit) {
        this.profit = profit;
    }

    @GetMapping
    public ResponseEntity<ProfitService.Report> report(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ResponseEntity.ok(profit.report(month != null ? month : YearMonth.now()));
    }

    @PutMapping("/settings")
    public ResponseEntity<ProfitService.Settings> update(@Valid @RequestBody SettingsRequest req,
                                                         Authentication authentication) {
        String actor = authentication != null && authentication.getPrincipal() != null
                ? authentication.getPrincipal().toString() : "owner";
        return ResponseEntity.ok(profit.updateSettings(
                new ProfitService.Settings(req.runningCostMonthly(), req.feePct(), req.feeGstPct()), actor));
    }

    @GetMapping("/ping")
    public ResponseEntity<Map<String, String>> ping() {
        return ResponseEntity.ok(Map.of("ok", "true"));
    }
}
