package com.classsight.controller;

import com.classsight.entity.OwnerCost;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.ProfitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/** Platform-owner profit and editable costs endpoints. Real paid payments only. */
@RestController
@RequestMapping({"/api/owner/profit", "/owner/profit"})
public class OwnerProfitController {

    public record SettingsRequest(@NotNull @DecimalMin("0") BigDecimal feePct,
                                  @NotNull @DecimalMin("0") BigDecimal feeGstPct) {}

    public record CostBody(@NotBlank String name,
                           @NotNull @DecimalMin("0") BigDecimal amountInr,
                           @NotNull OwnerCost.Period period,
                           Integer spreadMonths,
                           @NotNull LocalDate startDate,
                           LocalDate endDate,
                           String note) {}

    private final ProfitService profit;
    private final UserRepository users;
    private final ClientIpResolver clientIpResolver;

    public OwnerProfitController(ProfitService profit, UserRepository users, ClientIpResolver clientIpResolver) {
        this.profit = profit;
        this.users = users;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public ResponseEntity<ProfitService.Report> report(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth from,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        return ResponseEntity.ok(profit.report(month != null ? month : YearMonth.now(), from, to));
    }

    @PutMapping("/settings")
    public ResponseEntity<ProfitService.Settings> update(@Valid @RequestBody SettingsRequest req,
                                                         Authentication authentication,
                                                         HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(profit.updateSettings(
                new ProfitService.Settings(req.feePct(), req.feeGstPct()),
                owner.getId(), owner.getUsername(), clientIpResolver.resolve(request)));
    }

    @GetMapping("/costs")
    public ResponseEntity<List<OwnerCost>> listCosts() {
        return ResponseEntity.ok(profit.listCosts());
    }

    @PostMapping("/costs")
    public ResponseEntity<OwnerCost> addCost(@Valid @RequestBody CostBody body,
                                             Authentication authentication,
                                             HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(profit.addCost(
                new ProfitService.CostRequest(body.name(), body.amountInr(), body.period(),
                        body.spreadMonths(), body.startDate(), body.endDate(), body.note()),
                owner.getId(), clientIpResolver.resolve(request)));
    }

    @PutMapping("/costs/{id}")
    public ResponseEntity<OwnerCost> updateCost(@PathVariable long id,
                                                @Valid @RequestBody CostBody body,
                                                Authentication authentication,
                                                HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(profit.updateCost(
                id,
                new ProfitService.CostRequest(body.name(), body.amountInr(), body.period(),
                        body.spreadMonths(), body.startDate(), body.endDate(), body.note()),
                owner.getId(), clientIpResolver.resolve(request)));
    }

    @DeleteMapping("/costs/{id}")
    public ResponseEntity<Map<String, String>> deleteCost(@PathVariable long id,
                                                          Authentication authentication,
                                                          HttpServletRequest request) {
        User owner = requireOwner(authentication);
        profit.deleteCost(id, owner.getId(), clientIpResolver.resolve(request));
        return ResponseEntity.ok(Map.of("status", "deleted"));
    }

    @PostMapping("/costs/examples")
    public ResponseEntity<List<OwnerCost>> addExamples(Authentication authentication, HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(profit.addExampleCosts(owner.getId(), clientIpResolver.resolve(request)));
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth from,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        byte[] csv = profit.exportCsv(month != null ? month : YearMonth.now(), from, to)
                .getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"profit-and-costs.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(csv);
    }

    @GetMapping("/ping")
    public ResponseEntity<Map<String, String>> ping() {
        return ResponseEntity.ok(Map.of("ok", "true"));
    }

    private User requireOwner(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new AccessDeniedException("Authentication required");
        }
        User user = users.findByUsername(details.getUsername())
                .orElseGet(() -> users.findByEmail(details.getUsername())
                        .orElseThrow(() -> new AccessDeniedException("User not found")));
        if (user.getRole() != User.Role.PLATFORM_OWNER) {
            throw new AccessDeniedException("Platform owner role required");
        }
        return user;
    }
}
