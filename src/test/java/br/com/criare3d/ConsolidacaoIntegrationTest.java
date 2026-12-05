package br.com.criare3d;

import br.com.criare3d.dto.CalculoRequest;
import br.com.criare3d.dto.ItemCalculoRequest;
import br.com.criare3d.dto.PedidoDadosRequest;
import br.com.criare3d.dto.SelecaoPedidoRequest;
import br.com.criare3d.models.*;
import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.repository.*;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Executar apenas contra banco descartável: -Dcriare.integration=true e CRIARE_TEST_DB_URL.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "criare.integration", matches = "true")
@TestPropertySource(properties = {"spring.datasource.url=${CRIARE_TEST_DB_URL:jdbc:postgresql://127.0.0.1:55445/postgres}", "criare.api.jwt.secret=YWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWE=", "spring.datasource.username=${CRIARE_TEST_DB_USER:codex_review}", "spring.datasource.password=${CRIARE_TEST_DB_PASSWORD:}"})
class ConsolidacaoIntegrationTest {
    @Autowired
    TenantRepository tenants;
    @Autowired
    UsuarioRepository usuarios;
    @Autowired
    ConfiguracaoRepository configs;
    @Autowired
    CustoLojaRepository custos;
    @Autowired
    PecaRepository pecas;
    @Autowired
    ImpressoraRepository impressoras;
    @Autowired
    EmbalagemRepository embalagens;
    @Autowired
    FilamentoRepository filamentos;
    @Autowired
    CalculoHistoricoRepository historicos;
    @Autowired
    VendaCalculoRepository vendas;
    @Autowired
    VendaProdutoLojaRepository outras;
    @Autowired
    CompradorRepository compradores;
    @Autowired
    MovimentacaoRepository movimentos;
    @Autowired
    FotoCalculoService fotos;
    @Autowired
    OrcamentoPedidoService orcamentos;
    @Autowired
    OperacaoPedidoService operacoes;
    @Autowired
    CalculoService calculos;
    @Autowired
    HistoricoCalculoService salvar;
    @Autowired
    VendaService vender;
    @Autowired
    OutrasVendasService loja;
    @Autowired
    br.com.criare3d.controller.CatalogoOpcoesController catalogo;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlatformTransactionManager manager;
    private final List<UUID> criados = new ArrayList<>();

    @Autowired br.com.criare3d.api.auth.ApiAuthService authApi;
    @Autowired br.com.criare3d.api.auth.ApiJwtService jwtApi;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;

    @Test
    void rotacaoEReusoDeRefreshRevogamFamiliaNoBancoMesmoComExcecao() {
        var u = conta();
        u.setPassword(encoder.encode("SenhaCorreta123!"));
        usuarios.saveAndFlush(u);
        var primeiro = authApi.login(u.getEmail(), "SenhaCorreta123!", "127.0.0.1");
        UUID familia = UUID.fromString(jwtApi.ler(primeiro.accessToken()).getClaimAsString("sid"));
        var segundo = authApi.refresh(primeiro.refreshToken());
        assertThat(segundo.refreshToken()).isNotEqualTo(primeiro.refreshToken());
        assertThat(authApi.familiaAtiva(familia, u.getId())).isTrue();
        assertThatIllegalArgumentException().isThrownBy(() -> authApi.refresh(primeiro.refreshToken()));
        assertThat(authApi.familiaAtiva(familia, u.getId())).isFalse();
        assertThatIllegalArgumentException().isThrownBy(() -> authApi.refresh(segundo.refreshToken()));
        var c = new Comprador();c.setNome("Cliente protegido");compradores.saveAndFlush(c);
        conta();
        assertThat(compradores.findById(c.getId())).isEmpty();
    }

    @Test
    void refreshConcorrenteNaoEmiteDoisParesValidos() throws Exception {
        var u = conta();
        u.setPassword(encoder.encode("SenhaCorreta123!"));usuarios.saveAndFlush(u);
        var primeiro = authApi.login(u.getEmail(), "SenhaCorreta123!", "127.0.0.2");
        UUID familia = UUID.fromString(jwtApi.ler(primeiro.accessToken()).getClaimAsString("sid"));
        var inicio = new java.util.concurrent.CyclicBarrier(2);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> renovar = () -> {
                inicio.await(10, java.util.concurrent.TimeUnit.SECONDS);
                try { authApi.refresh(primeiro.refreshToken()); return true; }
                catch (br.com.criare3d.api.auth.ApiAuthService.RefreshReutilizado e) { return false; }
            };
            var a = executor.submit(renovar);
            var b = executor.submit(renovar);
            assertThat(List.of(a.get(15, java.util.concurrent.TimeUnit.SECONDS), b.get(15, java.util.concurrent.TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
        }
        assertThat(authApi.familiaAtiva(familia, u.getId())).isFalse();
    }

    private Usuario conta() {
        SecurityContextHolder.clearContext();
        var t = new Tenant();
        t.setNome("Loja integração");
        t.setSlug("consolidacao-" + UUID.randomUUID());
        t.setAtivo(true);
        t.setCorPrimaria("#86202d");
        t.setCorDestaque("#a8b5a0");
        t.setCorFundo("#f4eee4");
        tenants.saveAndFlush(t);
        criados.add(t.getId());
        var u = usuarios.saveAndFlush(Usuario.builder().email(UUID.randomUUID() + "@teste.local").password("hash-testado-em-outra-suite").perfil(Perfil.USER).tenant(t).build());
        autenticar(u);
        return u;
    }

    private void autenticar(Usuario u) {
        var p = new UsuarioPrincipal(u);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(p, null, p.getAuthorities()));
    }

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
        for (var tenant : criados) {
            for (var tabela : List.of("api_refresh_token", "api_sessao", "calculo_rascunho", "movimentacao", "operacao_confirmada", "venda_produto_loja", "produto_loja", "rateio_custo_historico", "custo_loja", "foto_item_pedido", "venda_calculo", "item_pedido", "pedido_orcamento", "comprador", "custo_personalizado", "planejamento_producao", "falha_producao", "calculo_foto", "item_calculo_historico", "calculo_historico", "configuracao", "filamento", "impressora", "embalagem", "peca", "usuario"))
                jdbc.update("DELETE FROM " + tabela + " WHERE tenant_id=?", tenant);
            jdbc.update("DELETE FROM tenant WHERE id=?", tenant);
        }
    }

    @Test
    void calculoOrcamentoProducaoVendaECancelamentoMantemPrecosESaldos() {
        var usuario = conta();
        var c = ConfiguracaoPadrao.criar();
        c.setEmbalagemFixa(true);
        c.setCustoEmbalagemFixa(new BigDecimal("2"));
        c.setTarifaEnergiaKwh(BigDecimal.ONE);
        configs.saveAndFlush(c);
        var f = new Filamento();
        f.setNome("PLA");
        f.setCor("Preto");
        f.setPesoRoloGramas(new BigDecimal("1000"));
        f.setPrecoRolo(new BigDecimal("100"));
        f.setEstoqueGramas(new BigDecimal("1000"));
        f.setUsuario(usuario);
        filamentos.saveAndFlush(f);
        var i = Impressora.builder().nome("Impressora teste").modelo("Modelo teste").potenciaWatts(new BigDecimal("100")).tempoAquecimentoMinutos(0).build();
        impressoras.saveAndFlush(i);
        var p = Peca.builder().nome("Peça teste").quantidadeFilamentoGramas(BigDecimal.TEN).tempoImpressaoMinutos(30L).build();
        pecas.saveAndFlush(p);
        var r = new CalculoRequest();
        r.setPecaId(p.getId());
        r.setImpressoraId(i.getId());
        r.setUnidades(1);
        r.setPecasPorImpressao(1);
        r.setTempoImpressaoMinutos(30L);
        r.setMarkupPercentual(new BigDecimal("50"));
        var item = new ItemCalculoRequest();
        item.setFilamentoId(f.getId());
        item.setQuantidadeFilamentoGramas(BigDecimal.TEN);
        r.setFilamentos(List.of(item));
        var custo = new CustoLoja();
        custo.setDescricao("Despesa original");
        custo.setInicio(LocalDate.of(2020, 1, 1));
        custo.setMeta(new BigDecimal("1500"));
        custo.setTipo(CustoLoja.Tipo.VALOR_UNIDADE);
        custo.setValor(new BigDecimal("5"));
        custos.saveAndFlush(custo);
        var original = salvar.create(calculos.calcular(r));
        byte[] imagem = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j1xoAAAAASUVORK5CYII=");
        fotos.salvar(original.getId(), "image/png", imagem);
        assertThat(historicos.findById(original.getId()).orElseThrow().getTemFoto()).isTrue();
        assertThat(fotos.buscarConteudoFoto(original.getId(), false).orElseThrow().bytes()).containsExactly(imagem);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            filamentos.findById(f.getId()).orElseThrow().setPrecoRolo(new BigDecimal("900"));
            custos.findById(custo.getId()).orElseThrow().setValor(new BigDecimal("50"));
            var cfg = configs.findById(c.getId()).orElseThrow();
            cfg.setEmbalagemFixa(false);
            cfg.setTarifaEnergiaKwh(new BigDecimal("9"));
        });
        var embalagem = new Embalagem();
        embalagem.setNome("Caixa atual");
        embalagem.setCustoUnitario(new BigDecimal("3"));
        embalagens.saveAndFlush(embalagem);
        var selecao = new SelecaoPedidoRequest();
        selecao.setCustosAtuais(true);
        selecao.setEmbalagemAtualId(embalagem.getId());
        var escolhido = new SelecaoPedidoRequest.Item();
        escolhido.setSelecionado(true);
        escolhido.setReferencia(original.getId());
        selecao.setItens(List.of(escolhido));
        var recalculado = orcamentos.adicionarVarios(null, selecao);
        assertThat(recalculado.getItens().getFirst().getCusto()).isGreaterThan(original.getCustoTotal());
        var pedido = orcamentos.iniciar(original.getId(), 3, 0);
        var id = pedido.getId();
        assertThat(pedido.getItens().getFirst().getCusto()).isEqualByComparingTo(original.getCustoTotal().multiply(new BigDecimal("3")));
        var comprador = new Comprador();
        comprador.setNome("Cliente vinculado");
        comprador.setTelefone("11999991234");
        compradores.saveAndFlush(comprador);
        var dados = new PedidoDadosRequest();
        dados.setCompradorId(comprador.getId());
        dados.setTitulo("Proposta teste");
        dados.setCliente("Cliente teste");
        dados.setContato("11999991234");
        dados.setEmail("cliente@example.com");
        orcamentos.salvarDados(id, dados);
        orcamentos.enviar(id);
        var atual = orcamentos.buscar(id);
        operacoes.aprovar(id, atual.getRevisao());
        atual = orcamentos.buscar(id);
        operacoes.produzir(id, atual.getItens().getFirst().getId(), atual.getRevisao());
        atual = orcamentos.buscar(id);
        var lote = atual.getItens().getFirst().getLoteProducao().getId();
        operacoes.entregar(id, atual.getRevisao());
        assertThat(historicos.findById(lote).orElseThrow().getUnidadesVendidas()).isEqualTo(3);
        assertThat(filamentos.findById(f.getId()).orElseThrow().getEstoqueGramas()).isEqualByComparingTo("970");
        var consumo = movimentos.findAll().stream().filter(m -> "PRODUCAO".equals(m.getTipo())).findFirst().orElseThrow();
        assertThat(consumo.getFilamentoId()).isEqualTo(f.getId());
        assertThat(consumo.getSaldoApos()).isEqualByComparingTo("970");
        atual = orcamentos.buscar(id);
        operacoes.cancelar(id, atual.getRevisao());
        assertThat(historicos.findById(lote).orElseThrow().getUnidadesVendidas()).isZero();
        var chave = UUID.randomUUID();
        assertThat(vender.registrarVenda(lote, 1, null, null, null, chave)).isEqualTo(ResultadoOperacao.OK);
        vender.registrarVenda(lote, 1, null, null, null, chave);
        assertThat(historicos.findById(lote).orElseThrow().getUnidadesVendidas()).isEqualTo(1);
        assertThatIllegalArgumentException().isThrownBy(() -> vender.registrarVenda(lote, 2, null, null, null, chave));
        assertThat(orcamentos.buscar(id).getEmail()).isEqualTo("cliente@example.com");
        assertThat(orcamentos.listarDoComprador(comprador.getId(), "", 0, false, null).getTotalElements()).isEqualTo(1);
        assertThat(historicos.findById(lote).orElseThrow().getCustoLoja()).isEqualByComparingTo("5");
        assertThat(movimentos.count()).isGreaterThanOrEqualTo(4);
    }

    @Test
    void embalagemCompartilhadaIdempotenciaBuscaEIsolamento() {
        var a = conta();
        var produto = loja.salvar(null, "LED", new BigDecimal("2.50"), BigDecimal.ONE);
        var hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        var chave = UUID.randomUUID();
        var venda = loja.vender(produto.getId(), 10, null, null, hoje, VendaProdutoLoja.TipoEmbalagem.PERSONALIZADA, null, BigDecimal.ONE, 1, chave);
        var repetida = loja.vender(produto.getId(), 10, null, null, hoje, VendaProdutoLoja.TipoEmbalagem.PERSONALIZADA, null, BigDecimal.ONE, 1, chave);
        assertThat(repetida.getId()).isEqualTo(venda.getId());
        assertThat(outras.resumir(hoje.atStartOfDay(), hoje.plusDays(1).atStartOfDay()).getLucro()).isEqualByComparingTo("14");
        loja.cancelar(venda.getId(), 5);
        assertThat(outras.resumir(hoje.atStartOfDay(), hoje.plusDays(1).atStartOfDay()).getLucro()).isEqualByComparingTo("7");
        for (int n = 0; n < 25; n++) {
            var c = new Comprador();
            c.setNome(String.format("Comprador %02d", n));
            c.setEmail("cliente" + n + "@example.com");
            compradores.saveAndFlush(c);
        }
        assertThat(catalogo.buscar("comprador", "", 0).itens()).hasSize(20);
        assertThat(catalogo.buscar("comprador", "", 1).itens()).hasSize(5);
        assertThat(catalogo.buscar("comprador", "24", 0).itens()).hasSize(1);
        var comprador = compradores.findAll().getFirst();
        conta();
        assertThat(compradores.findById(comprador.getId())).isEmpty();
        assertThat(outras.findById(venda.getId())).isEmpty();
        assertThat(catalogo.buscar("comprador", "", 0).itens()).isEmpty();
        assertThat(movimentos.count()).isZero();
        autenticar(a);
        assertThat(compradores.count()).isEqualTo(25);
    }

    @Test
    void confirmacoesSimultaneasCriamUmaUnicaVenda() throws Exception {
        var a = conta();
        var produto = loja.salvar(null, "Venda simultânea", BigDecimal.TEN, BigDecimal.ONE);
        var chave = UUID.randomUUID();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var largada = new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.concurrent.Callable<UUID> enviar = () -> {
                autenticar(a);
                try {
                    largada.await();
                    return loja.vender(produto.getId(), 1, null, null, null, VendaProdutoLoja.TipoEmbalagem.SEM, null, null, 1, chave).getId();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            var primeira = pool.submit(enviar);
            var segunda = pool.submit(enviar);
            largada.countDown();
            assertThat(primeira.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(segunda.get(15, java.util.concurrent.TimeUnit.SECONDS));
            assertThat(outras.count()).isEqualTo(1);
            assertThat(movimentos.count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void dashboardArredondaEmbalagemCompartilhadaComoADetalheDaVenda() {
        conta();
        var produto = loja.salvar(null, "Arredondamento", new BigDecimal("2.50"), BigDecimal.ONE);
        var hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        var venda = loja.vender(produto.getId(), 3, null, null, hoje, VendaProdutoLoja.TipoEmbalagem.PERSONALIZADA, null, BigDecimal.ONE, 1);
        loja.cancelar(venda.getId(), 2);
        var detalhe = outras.findById(venda.getId()).orElseThrow();
        var resumo = outras.resumir(hoje.atStartOfDay(), hoje.plusDays(1).atStartOfDay());
        assertThat(detalhe.getLucro()).isEqualByComparingTo("1.17");
        assertThat(resumo.getLucro()).isEqualByComparingTo(detalhe.getLucro());
    }

    @Autowired
    br.com.criare3d.controller.CompradorController clientesTela;
    @Autowired
    br.com.criare3d.controller.MovimentacaoController extratoTela;
    @Autowired
    br.com.criare3d.controller.PedidoOrcamentoController pedidosTela;
    @Autowired
    MovimentacaoService registrarMovimento;
    @Autowired
    CalculoRascunhoService rascunhosCalculo;
    @Autowired
    FotoRascunhoService fotosRascunho;

    @Test
    void rascunhoReabreSemSessaoEIsoleFotosDeDuasAbasEDeOutraConta() {
        var usuario = conta();
        var primeiro = rascunhosCalculo.abrir(null, true);
        var segundo = rascunhosCalculo.abrir(null, true);
        var formulario = new br.com.criare3d.dto.RascunhoFormulario(Map.of("unidades", "5"), List.of(), 2, 1L);
        primeiro.setAttribute("formulario", formulario);
        byte[] foto = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j1xoAAAAASUVORK5CYII=");
        var fotoPrimeiro = fotosRascunho.salvar(primeiro.getId(), "image/png", foto);
        var fotoSegundo = fotosRascunho.salvar(segundo.getId(), "image/png", foto);
        primeiro.setAttribute("fotoCalculoId", fotoPrimeiro);
        segundo.setAttribute("fotoCalculoId", fotoSegundo);
        assertThat(rascunhosCalculo.abrir(primeiro.getId(), false).getDados().getFormulario()).isEqualTo(formulario);
        assertThat(fotosRascunho.buscar(fotoPrimeiro)).isPresent();
        assertThat(fotosRascunho.buscar(fotoSegundo)).isPresent();
        conta();
        assertThatIllegalArgumentException().isThrownBy(() -> rascunhosCalculo.abrir(primeiro.getId(), false));
        assertThat(fotosRascunho.buscar(fotoPrimeiro)).isEmpty();
        autenticar(usuario);
        assertThat(rascunhosCalculo.abrir(primeiro.getId(), false).getDados().getFotoCalculoId()).isEqualTo(fotoPrimeiro);
    }

    @Test
    void indicadoresEResumosDeClientesRespeitamStatusEContaETelefoneNormalizado() {
        var u = conta();
        var cliente = new Comprador();
        cliente.setNome("Cliente com pedidos");
        cliente.setTelefone("+55 (11) 99999-1234");
        compradores.saveAndFlush(cliente);
        assertThat(compradores.porTelefone("11999991234")).extracting(Comprador::getId).containsExactly(cliente.getId());
        var inativo = new Comprador();
        inativo.setNome("Sem pedido recente");
        compradores.saveAndFlush(inativo);
        var arquivado = new Comprador();
        arquivado.setNome("Arquivado");
        arquivado.setArquivado(true);
        compradores.saveAndFlush(arquivado);
        var agora = java.time.LocalDateTime.now();
        for (var status : List.of(br.com.criare3d.models.enums.StatusPedido.ENVIADO,
            br.com.criare3d.models.enums.StatusPedido.ENTREGUE,
            br.com.criare3d.models.enums.StatusPedido.CANCELADO)) {
            var pedido = new PedidoOrcamento();
            pedido.setCompradorId(cliente.getId());
            pedido.setStatus(status);
            pedido.setCriadoEm(agora);
            pedidosRepository.saveAndFlush(pedido);
        }
        var indicadores = compradores.contadores(u.getTenant().getId(), agora.minusDays(60));
        assertThat(indicadores.getAtivos()).isEqualTo(2);
        assertThat(indicadores.getArquivados()).isEqualTo(1);
        assertThat(indicadores.getComAndamento()).isEqualTo(1);
        assertThat(indicadores.getSemOrcamento()).isEqualTo(1);
        var resumo = pedidosRepository.resumoPorComprador(List.of(cliente.getId())).getFirst();
        assertThat(resumo.getTotal()).isEqualTo(2);
        assertThat(resumo.getAbertos()).isEqualTo(1);
        conta();
        assertThat(compradores.porTelefone("11999991234")).isEmpty();
        var outros = compradores.contadores(new UsuarioLogadoService().buscarTenantIdAtual(), agora.minusDays(60));
        assertThat(outros.getAtivos()).isZero();
        assertThat(outros.getComAndamento()).isZero();
        assertThat(pedidosRepository.resumoPorComprador(List.of(cliente.getId()))).isEmpty();
    }

    @Autowired
    PedidoOrcamentoRepository pedidosRepository;

    @Test
    void clientesExtratoFiltrosESaldoFuncionamNoBanco() {
        var u = conta();
        var c = new Comprador();
        c.setNome("Cliente exemplo");
        c.setTelefone("+55 (11) 94541-4013");
        c.setEmail("cliente@exemplo.test");
        compradores.saveAndFlush(c);
        assertThat(compradores.pesquisar("11945414013", "11945414013", false, org.springframework.data.domain.PageRequest.of(0, 20)).getContent()).hasSize(1);
        var duplicado = new Comprador();
        duplicado.setNome("Duplicado");
        duplicado.setTelefone("11945414013");
        duplicado.setEmail("CLIENTE@EXEMPLO.TEST");
        var erros = new org.springframework.validation.BeanPropertyBindingResult(duplicado, "comprador");
        assertThat(clientesTela.salvar(duplicado, erros, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap()).getStatus()).isEqualTo(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(erros.hasFieldErrors("telefone")).isTrue();
        assertThat(erros.hasFieldErrors("email")).isTrue();
        var nova = pedidosTela.novo(null, c.getId());
        var dados = (PedidoDadosRequest) nova.getModel().get("dados");
        assertThat(dados.getCompradorId()).isEqualTo(c.getId());
        assertThat(dados.getEmail()).isEqualTo(c.getEmail());
        var tela = clientesTela.listar("", 0, false, null);
        assertThat(tela.getModel().get("totalAtivos")).isEqualTo(1L);
        var f = new Filamento();
        f.setNome("PLA");
        f.setCor("Preto");
        f.setPesoRoloGramas(new BigDecimal("1000"));
        f.setPrecoRolo(BigDecimal.TEN);
        f.setEstoqueGramas(new BigDecimal("1000"));
        f.setUsuario(u);
        filamentos.saveAndFlush(f);
        registrarMovimento.registrar("SALDO_INICIAL", "PLA", new BigDecimal("1000"), "g", "filamento", f.getId(), f.getId(), new BigDecimal("1000"));
        registrarMovimento.registrar("PRODUCAO", "PLA - Peça", new BigDecimal("-100"), "g", "lote", UUID.randomUUID(), f.getId(), new BigDecimal("900"));
        registrarMovimento.registrar("VENDA_3D", "Peça", new BigDecimal("-2"), "un.", "lote", UUID.randomUUID());
        var inicio = LocalDate.of(2000, 1, 1);
        var fim = LocalDate.of(2100, 1, 1);
        var mv = extratoTela.listar(inicio, fim, "", "", "", null, false, 0, false, new UsuarioPrincipal(u));
        var pagina = (org.springframework.data.domain.Page<?>) mv.getModel().get("pagina");
        assertThat(pagina.getTotalElements()).isEqualTo(2);
        assertThat(mv.getModel().get("resumoSaiu").toString()).contains("100 g").doesNotContain("un.");
        assertThat(extratoTela.listar(inicio, fim, "", "", "", null, true, 0, false, new UsuarioPrincipal(u)).getModel().get("pagina")).isInstanceOfSatisfying(org.springframework.data.domain.Page.class, paginaSaldo -> assertThat(paginaSaldo.getTotalElements()).isEqualTo(3));
        clientesTela.estado(c.getId(), true, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());
        var errosArquivado = new org.springframework.validation.BeanPropertyBindingResult(duplicado, "comprador");
        clientesTela.salvar(duplicado, errosArquivado, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());
        assertThat(errosArquivado.getFieldError("telefone").getDefaultMessage()).contains("arquivado");
        assertThat(clientesTela.estado(c.getId(), false, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap())).isEqualTo("redirect:/compradores?arquivados=true");
        var filtrada = extratoTela.listar(inicio, fim, "", "saida", "", f.getId(), false, 0, false, new UsuarioPrincipal(u));
        var filtrados = (org.springframework.data.domain.Page<Movimentacao>) filtrada.getModel().get("pagina");
        assertThat(filtrados.getContent()).hasSize(1);
        assertThat(filtrados.getContent().getFirst().getSaldoApos()).isEqualByComparingTo("900");
        var csv = extratoTela.exportar(inicio, fim, "", "saida", "", f.getId(), false, false, new UsuarioPrincipal(u));
        assertThat(new String(csv.getBody(), java.nio.charset.StandardCharsets.UTF_8)).contains("Produção", "900").doesNotContain("Saldo de abertura");

        var operacao = UUID.randomUUID();
        var lote = UUID.randomUUID();
        registrarMovimento.registrar("PRODUCAO", "Peça agrupada", BigDecimal.ONE, "un.", "lote", lote, null, null, operacao);
        for (int material = 0; material < 10; material++)
            registrarMovimento.registrar("PRODUCAO", "PLA - Peça agrupada", BigDecimal.TEN.negate(), "g", "lote",
                    lote, f.getId(), new BigDecimal("900"), operacao);
        var filtro = new br.com.criare3d.dto.FiltroMovimentacao(inicio, fim, "", "", "Peça agrupada", null, false, false);
        var primeira = org.springframework.data.domain.PageRequest.of(0, 1);
        var agrupado = registrarMovimento.agrupado(filtro, "", primeira);
        assertThat(agrupado.pagina().getTotalElements()).isEqualTo(1);
        assertThat(agrupado.pagina().getContent().getFirst()).hasSize(11);
        assertThat(registrarMovimento.agrupado(filtro, "filamentos", primeira).pagina().getContent().getFirst()).hasSize(10);
        assertThat(registrarMovimento.agrupado(filtro, "estoque", primeira).pagina().getContent().getFirst()).hasSize(1);
    }
}
