package br.com.criare3d.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Service
public class DashboardSnapshotService {
    public record Snapshot(long pedidosAbertos, long pecasEstoque) {}
    private final JdbcTemplate jdbc;

    public DashboardSnapshotService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Keep one end-of-day value per tenant so comparisons never derive fake history from today's value. */
    @Scheduled(cron = "${criare.dashboard-snapshot.cron:0 55 23 * * *}", zone = "America/Sao_Paulo")
    @Transactional
    public void capturarTodos() {
        LocalDate hoje = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
        jdbc.update("""
            INSERT INTO dashboard_snapshot_diario (tenant_id, data_snapshot, pedidos_abertos, pecas_estoque)
            SELECT t.id, ?,
              (SELECT COUNT(*) FROM pedido_orcamento p WHERE p.tenant_id=t.id AND NOT p.arquivado
                AND p.status IN ('ENVIADO','APROVADO','PRONTO')),
              (SELECT COALESCE(SUM(GREATEST(h.unidades_hist - COALESCE(h.unidades_vendidas_hist,0),0)),0)
                FROM calculo_historico h WHERE h.tenant_id=t.id AND h.produzido_hist=true)
            FROM tenant t
            ON CONFLICT (tenant_id, data_snapshot) DO UPDATE SET
              pedidos_abertos=EXCLUDED.pedidos_abertos, pecas_estoque=EXCLUDED.pecas_estoque
            """, hoje);
    }

    public Optional<Snapshot> anterior(UUID tenant, LocalDate dataLimite) {
        return jdbc.query("""
            SELECT pedidos_abertos, pecas_estoque FROM dashboard_snapshot_diario
            WHERE tenant_id=? AND data_snapshot<=? ORDER BY data_snapshot DESC LIMIT 1
            """, rs -> rs.next() ? Optional.of(new Snapshot(rs.getLong(1), rs.getLong(2))) : Optional.empty(), tenant, dataLimite);
    }
}
