package br.com.criare3d.service;

import br.com.criare3d.dto.ClienteAdminResumo;
import br.com.criare3d.repository.TenantRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class AdminVisaoGeralService {
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public AdminVisaoGeralService(TenantRepository tenants, JdbcTemplate jdbc, Clock clock) {
        this.tenants = tenants;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record Dia(LocalDate data, long calculos) {}
    public record VisaoGeral(long clientes, long ativos, long desativados, long acessaramNaSemana,
            long acessaramSemanaAnterior, long semUso, long calculos, long calculosNoMes, long calculosMesAnterior,
            long novasNoMes, long novasMesAnterior, List<Dia> dias, List<ClienteAdminResumo> usoPorCliente,
            List<ClienteAdminResumo> atencao, long maximoDia, long maiorUso) {}
    public record Detalhe(ClienteAdminResumo cliente, List<Dia> dias, long calculosNoPeriodo,
            long maximoDia) {}

    public VisaoGeral geral() {
        var todos = tenants.listarClientesAdmin().stream()
                .filter(cliente -> cliente.getExcluidoEm() == null)
                .toList();
        LocalDateTime agora = LocalDateTime.now(clock);
        var ativos = todos.stream().filter(c -> Boolean.TRUE.equals(c.getAtivo())).count();
        var acessaram = todos.stream().filter(c -> c.getUltimoAcesso() != null
                && !c.getUltimoAcesso().isBefore(agora.minusDays(7))).count();
        var semUso = todos.stream().filter(c -> c.getQuantidadeCalculos() == null
                || c.getQuantidadeCalculos() == 0).count();
        long calculos = todos.stream().mapToLong(c -> c.getQuantidadeCalculos() == null
                ? 0 : c.getQuantidadeCalculos()).sum();
        var uso = todos.stream().sorted(Comparator.comparingLong(
                (ClienteAdminResumo c) -> c.getQuantidadeCalculos() == null ? 0 : c.getQuantidadeCalculos())
                .reversed().thenComparing(ClienteAdminResumo::getNome,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))).toList();
        var atencao = todos.stream().filter(c -> c.getUltimoAcesso() == null
                || c.getUltimoAcesso().isBefore(agora.minusDays(7)))
                .sorted(Comparator.comparing(ClienteAdminResumo::getUltimoAcesso,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .limit(5).toList();
        LocalDate hoje = LocalDate.now(clock);
        LocalDate inicioMes = hoje.withDayOfMonth(1);
        long calculosNoMes = jdbc.queryForObject("select count(*) from calculo_historico where data_hist >= ? and data_hist < ?",
                Long.class, inicioMes.atStartOfDay(), hoje.plusDays(1).atStartOfDay());
        LocalDate inicioMesAnterior = inicioMes.minusMonths(1);
        LocalDate fimMesAnteriorComparavel = inicioMesAnterior.plusDays(
                Math.min(hoje.getDayOfMonth(), inicioMesAnterior.lengthOfMonth()));
        long calculosMesAnterior = jdbc.queryForObject("select count(*) from calculo_historico where data_hist >= ? and data_hist < ?",
                Long.class, inicioMesAnterior.atStartOfDay(), fimMesAnteriorComparavel.atStartOfDay());
        long novasNoMes = jdbc.queryForObject("select count(*) from admin_evento where tipo = 'cadastro' and criado_em >= ?",
                Long.class, inicioMes.atStartOfDay());
        long novasMesAnterior = jdbc.queryForObject("select count(*) from admin_evento where tipo = 'cadastro' and criado_em >= ? and criado_em < ?",
                Long.class, inicioMesAnterior.atStartOfDay(), fimMesAnteriorComparavel.atStartOfDay());
        long acessaramSemanaAnterior = jdbc.queryForObject("""
                select count(distinct tenant_id) from admin_evento
                where tipo = 'acesso' and criado_em >= ? and criado_em < ? and tenant_id is not null
                """, Long.class, agora.minusDays(14), agora.minusDays(7));
        var dias = serieGeral(hoje.minusDays(13), hoje.plusDays(1));
        long maximoDia = Math.max(1, dias.stream().mapToLong(Dia::calculos).max().orElse(0));
        long maiorUso = Math.max(1, uso.stream().mapToLong(c -> c.getQuantidadeCalculos() == null
                ? 0 : c.getQuantidadeCalculos()).max().orElse(0));
        return new VisaoGeral(todos.size(), ativos, todos.size() - ativos, acessaram,
                acessaramSemanaAnterior, semUso, calculos, calculosNoMes, calculosMesAnterior,
                novasNoMes, novasMesAnterior, dias, uso, atencao, maximoDia, maiorUso);
    }

    public Detalhe detalhe(UUID id) {
        var cliente = tenants.listarClientesAdmin().stream()
                .filter(c -> id.equals(c.getId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Cliente não encontrado."));
        LocalDate hoje = LocalDate.now(clock);
        var serie = serieCliente(id, hoje.minusDays(13), hoje.plusDays(1));
        long maximoDia = Math.max(1, serie.stream().mapToLong(Dia::calculos).max().orElse(0));
        return new Detalhe(cliente, serie, serie.stream().mapToLong(Dia::calculos).sum(), maximoDia);
    }

    private List<Dia> serieGeral(LocalDate inicio, LocalDate fim) {
        var valores = jdbc.query("""
                select cast(data_hist as date) as dia, count(*) as total
                from calculo_historico
                where data_hist >= ? and data_hist < ?
                group by cast(data_hist as date)
                order by dia
                """, (rs, row) -> new Dia(rs.getDate("dia").toLocalDate(), rs.getLong("total")),
                inicio.atStartOfDay(), fim.atStartOfDay());
        return completarSerie(inicio, fim, valores);
    }

    private List<Dia> serieCliente(UUID id, LocalDate inicio, LocalDate fim) {
        var valores = jdbc.query("""
                select cast(data_hist as date) as dia, count(*) as total
                from calculo_historico
                where tenant_id = ? and data_hist >= ? and data_hist < ?
                group by cast(data_hist as date)
                order by dia
                """, (rs, row) -> new Dia(rs.getDate("dia").toLocalDate(), rs.getLong("total")),
                id, inicio.atStartOfDay(), fim.atStartOfDay());
        return completarSerie(inicio, fim, valores);
    }

    private List<Dia> completarSerie(LocalDate inicio, LocalDate fim, List<Dia> valores) {
        var porDia = new java.util.HashMap<LocalDate, Long>();
        valores.forEach(dia -> porDia.put(dia.data(), dia.calculos()));
        var serie = new ArrayList<Dia>();
        for (LocalDate data = inicio; data.isBefore(fim); data = data.plusDays(1))
            serie.add(new Dia(data, porDia.getOrDefault(data, 0L)));
        return List.copyOf(serie);
    }
}
