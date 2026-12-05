package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.simulation.application.port.in.GetLatestSimulationPort;
import com.emanudev.gestaofinanceira.simulation.domain.model.DailyPercentileBand;
import com.emanudev.gestaofinanceira.simulation.domain.model.RiskSimulationResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class RiskSimulationTools implements AssistantToolSet {

    static final int MAX_BAND_POINTS = 10;

    private final AssistantToolGuard guard;
    private final GetLatestSimulationPort latestSimulationPort;

    public RiskSimulationTools(AssistantToolGuard guard, GetLatestSimulationPort latestSimulationPort) {
        this.guard = guard;
        this.latestSimulationPort = latestSimulationPort;
    }

    @Tool(name = "getLatestSimulation", description = """
            Resultado da última simulação de risco de caixa (Monte Carlo): horizonte em dias, saldo inicial, \
            mediana do saldo final (P50), VaR 99% (perda que só é superada em 1% dos cenários), probabilidade \
            de o caixa ficar negativo (ruína) e uma amostra das faixas diárias P05, P50 e P95.""")
    public SimulationSummary getLatestSimulation(ToolContext toolContext) {
        return guard.run(toolContext, "getLatestSimulation", allowedRoles(), () -> latestSimulationPort.getLatestSimulation()
                .map(RiskSimulationTools::toSummary)
                .orElseGet(() -> new SimulationSummary(false, null, 0, 0, null, null, null, null, null, null, List.of())));
    }

    private static SimulationSummary toSummary(RiskSimulationResult result) {
        return new SimulationSummary(
                true,
                result.createdAt(),
                result.horizonDays(),
                result.numScenarios(),
                result.initialBalance().amount(),
                result.medianP50().amount(),
                result.var99().amount(),
                result.ruinProbabilityPct().value(),
                result.expectedDefaultRate().value(),
                result.variableCostShockPct().value(),
                sample(result.dailyBands())
        );
    }

    private static List<BandPoint> sample(List<DailyPercentileBand> bands) {
        if (bands == null || bands.isEmpty()) {
            return List.of();
        }
        int step = Math.max(1, (int) Math.ceil((double) bands.size() / MAX_BAND_POINTS));
        List<BandPoint> points = new ArrayList<>();
        for (int i = step - 1; i < bands.size(); i += step) {
            points.add(toPoint(bands.get(i)));
        }
        DailyPercentileBand last = bands.getLast();
        if (points.isEmpty() || !points.getLast().date().equals(last.date())) {
            points.add(toPoint(last));
        }
        return points;
    }

    private static BandPoint toPoint(DailyPercentileBand band) {
        return new BandPoint(band.date(), band.p05().amount(), band.p50().amount(), band.p95().amount());
    }

    public record BandPoint(LocalDate date, BigDecimal p05, BigDecimal p50, BigDecimal p95) {
    }

    public record SimulationSummary(
            boolean available,
            Instant executedAt,
            int horizonDays,
            int scenarios,
            BigDecimal initialBalance,
            BigDecimal medianFinalBalanceP50,
            BigDecimal valueAtRisk99,
            BigDecimal ruinProbabilityPct,
            BigDecimal expectedDefaultRatePct,
            BigDecimal variableCostShockPct,
            List<BandPoint> dailyBandsSample
    ) {
    }
}
