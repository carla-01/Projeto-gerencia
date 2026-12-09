/*
 * FilaSUS - teste de carga da posição em tempo real (SCRUM-60)
 * Driver DA-DES-I1-01 · Q-11 do Plano de Qualidade · US17 (Fila em tempo real)
 *
 * Meta: com 200 pacientes acompanhando a mesma fila pelo canal SSE, quando o profissional
 * chama o próximo, 95% recebem a nova posição em até 5 segundos (p95).
 *
 * Como rodar (homologação local, docs/devops/homologacao.txt):
 *   1. PostgreSQL ligado e back-end no ar em http://localhost:8080.
 *   2. Na raiz do repositório (Java 21 ou mais novo; não precisa compilar antes):
 *        java docs/qa/carga/TempoRealSse.java
 *      O psql pede a senha do banco uma vez; para não pedir, definir PGPASSWORD antes.
 *      Opções: -Dpacientes=200 -Dapi=http://localhost:8080 -Dpsql="C:\...\psql.exe"
 *      No PowerShell, opção com ponto vai entre aspas, e os acentos saem certos com
 *      "-Dstdout.encoding=UTF-8":
 *        java "-Dstdout.encoding=UTF-8" docs/qa/carga/TempoRealSse.java
 *   3. Copiar o resumo impresso no fim para docs/qa/carga/resultado-tempo-real-<data>.txt.
 *   4. Apagar os dados do teste com docs/qa/carga/limpar-dados-de-carga.sql.
 *
 * Preparação (fora da medição):
 *   - Cadastra um gestor fictício pelo /pacientes/autocadastro e troca o perfil dele para
 *     GESTOR no banco (psql), como no teste de queda (SCRUM-63): não há gestor fixo no banco.
 *   - O gestor cria o serviço "Teste de Carga" (00:00 às 23:59, limite de 300 senhas), um
 *     profissional nesse setor e uma recepcionista. Se o serviço já existe, é reaproveitado.
 *   - Cadastra 201 pacientes fictícios e cada um entra na fila. A recepção faz o check-in
 *     só da senha 1, que é a chamada; os outros 200 abrem o canal SSE da própria senha.
 *
 * Medição: o relógio começa logo antes do POST /api/profissional/chamadas. Para cada um dos
 * 200 canais, conta o tempo até chegar o evento "posicao" com uma posição a menos que a
 * inicial. Canal que não recebe em 30 s conta como falha.
 *
 * Dados: só fictícios. CPFs válidos só no cálculo dos dígitos, e-mails carga.*@exemplo.test.
 */
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class TempoRealSse {

    static final String API = System.getProperty("api", "http://localhost:8080");
    static final int PACIENTES = Integer.getInteger("pacientes", 200);
    static final String SERVICO = "Teste de Carga";
    static final String SENHA_DAS_CONTAS = "carga1234";
    static final double META_EM_SEGUNDOS = 5.0;
    static final Duration ESPERA_MAXIMA = Duration.ofSeconds(30);

    // Identifica a rodada: os CPFs e e-mails mudam a cada execução, então dá para rodar de novo.
    static final String RODADA = String.format("%05d", System.currentTimeMillis() % 100000);

    static final HttpClient HTTP = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    /** Um paciente que acompanha a fila: senha, posição inicial e quando a posição nova chegou. */
    static final class Acompanhante {
        final long senhaId;
        final String token;
        volatile int posicaoInicial = -1;
        volatile long chegadaNanos = -1;
        final CountDownLatch recebeuInicial = new CountDownLatch(1);
        final CountDownLatch recebeuNova = new CountDownLatch(1);

        Acompanhante(long senhaId, String token) {
            this.senhaId = senhaId;
            this.token = token;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Rodada " + RODADA + " - preparando " + (PACIENTES + 1) + " pacientes em " + API);

        // 1. Gestor fictício: autocadastro e troca do perfil no banco.
        String emailDoGestor = "carga.gestor." + RODADA + "@exemplo.test";
        autocadastrar("Gestor Carga", emailDoGestor, 900);
        psql("UPDATE usuario SET perfil = 'GESTOR' WHERE email = '" + emailDoGestor + "'");
        String gestor = login(emailDoGestor);

        // 2. Serviço do teste, profissional do setor e recepcionista.
        long servicoId = servicoDoTeste(gestor);
        String emailDoProfissional = "carga.profissional." + RODADA + "@exemplo.test";
        String emailDaRecepcao = "carga.recepcao." + RODADA + "@exemplo.test";
        cadastrarFuncionario(gestor, "Profissional Carga", emailDoProfissional, "PROFISSIONAL", servicoId, 901);
        cadastrarFuncionario(gestor, "Recepção Carga", emailDaRecepcao, "RECEPCIONISTA", null, 902);
        String profissional = login(emailDoProfissional);
        String recepcao = login(emailDaRecepcao);

        // 3. Pacientes na fila: o primeiro é chamado, os outros acompanham pelo canal.
        long senhaChamada = -1;
        List<Acompanhante> acompanhantes = new ArrayList<>();
        for (int i = 0; i <= PACIENTES; i++) {
            String email = "carga." + RODADA + "." + i + "@exemplo.test";
            autocadastrar("Paciente Carga " + (i + 1), email, i);
            String token = login(email);
            String senha = esperar(201, enviar("POST", "/api/paciente/senhas", token,
                "{\"servicoId\":" + servicoId + "}"), "entrada na fila do paciente " + (i + 1));
            long senhaId = numero(senha, "id");
            if (i == 0) {
                senhaChamada = senhaId;
            } else {
                acompanhantes.add(new Acompanhante(senhaId, token));
            }
            if ((i + 1) % 50 == 0) {
                System.out.println("  " + (i + 1) + " pacientes na fila");
            }
        }
        esperar(200, enviar("PUT", "/api/recepcao/senhas/" + senhaChamada + "/check-in", recepcao, null),
            "check-in da senha chamada");

        // 4. Abre os 200 canais e espera a posição inicial de cada um.
        ExecutorService leitores = Executors.newVirtualThreadPerTaskExecutor();
        for (Acompanhante a : acompanhantes) {
            leitores.submit(() -> acompanhar(a));
        }
        for (Acompanhante a : acompanhantes) {
            if (!a.recebeuInicial.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("O canal da senha " + a.senhaId + " não mandou a posição inicial.");
            }
        }
        System.out.println(acompanhantes.size() + " canais SSE abertos com a posição inicial.");
        Thread.sleep(2000);

        // 5. Medição: chama o próximo e espera a posição nova em cada canal.
        LocalDateTime inicio = LocalDateTime.now();
        long t0 = System.nanoTime();
        esperar(200, enviar("POST", "/api/profissional/chamadas", profissional, null), "chamada do próximo");
        long fimDaChamada = System.nanoTime();
        long limite = t0 + ESPERA_MAXIMA.toNanos();
        for (Acompanhante a : acompanhantes) {
            a.recebeuNova.await(Math.max(0, limite - System.nanoTime()), TimeUnit.NANOSECONDS);
        }
        leitores.shutdownNow();

        imprimirResultado(inicio, acompanhantes, t0, (fimDaChamada - t0) / 1e6);
        System.exit(0);
    }

    /** Lê o canal da senha linha a linha e anota a posição inicial e a chegada da posição nova. */
    static void acompanhar(Acompanhante a) {
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(API + "/api/paciente/senhas/" + a.senhaId + "/eventos"))
            .header("Accept", "text/event-stream")
            .header("Authorization", "Bearer " + a.token)
            .GET()
            .build();
        try {
            HttpResponse<Stream<String>> resposta = HTTP.send(pedido, HttpResponse.BodyHandlers.ofLines());
            if (resposta.statusCode() != 200) {
                System.err.println("Canal da senha " + a.senhaId + " respondeu " + resposta.statusCode());
                return;
            }
            resposta.body().forEach(linha -> {
                if (!linha.startsWith("data:")) {
                    return;
                }
                long agora = System.nanoTime();
                int posicao = (int) numero(linha, "posicao");
                if (a.posicaoInicial < 0) {
                    a.posicaoInicial = posicao;
                    a.recebeuInicial.countDown();
                } else if (a.chegadaNanos < 0 && posicao == a.posicaoInicial - 1) {
                    a.chegadaNanos = agora;
                    a.recebeuNova.countDown();
                }
            });
        } catch (IOException | InterruptedException e) {
            // O canal fecha no fim do teste (shutdownNow); antes disso, conta como falha no resultado.
        }
    }

    static void imprimirResultado(LocalDateTime inicio, List<Acompanhante> acompanhantes, long t0, double chamadaMs) {
        double[] tempos = acompanhantes.stream()
            .filter(a -> a.chegadaNanos > 0)
            .mapToDouble(a -> (a.chegadaNanos - t0) / 1e6)
            .sorted()
            .toArray();
        int falhas = acompanhantes.size() - tempos.length;
        double p95 = percentil(tempos, 95);
        boolean atendeu = falhas == 0 && p95 <= META_EM_SEGUNDOS * 1000;

        System.out.println();
        System.out.println("RESULTADO - SCRUM-60 · DA-DES-I1-01 · rodada " + RODADA);
        System.out.println("Início da medição: " + inicio.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
        System.out.println("Canais SSE acompanhando: " + acompanhantes.size());
        System.out.printf("Resposta do POST /api/profissional/chamadas: %.2f ms%n", chamadaMs);
        System.out.println("Receberam a posição nova: " + tempos.length + " de " + acompanhantes.size()
            + " (falhas: " + falhas + ")");
        if (tempos.length > 0) {
            System.out.printf("Tempo da chamada até a posição nova (ms): mínimo %.2f · média %.2f · mediana %.2f"
                    + " · p90 %.2f · p95 %.2f · máximo %.2f%n",
                tempos[0], Arrays.stream(tempos).average().orElse(0), percentil(tempos, 50),
                percentil(tempos, 90), p95, tempos[tempos.length - 1]);
        }
        System.out.printf("Meta: p95 até %.0f s para 95%% dos pacientes · obtido p95 = %.2f ms (%.3f s)%n",
            META_EM_SEGUNDOS, p95, p95 / 1000);
        System.out.println("Atendeu? " + (atendeu ? "Sim" : "Não"));
    }

    /** Percentil pelo método do posto mais próximo (o mesmo valor que aparece na lista). */
    static double percentil(double[] ordenados, int p) {
        if (ordenados.length == 0) {
            return Double.NaN;
        }
        int posto = (int) Math.ceil(p / 100.0 * ordenados.length);
        return ordenados[Math.max(0, posto - 1)];
    }

    // ---------------------------------------------------------------- preparação

    static long servicoDoTeste(String gestor) throws Exception {
        HttpResponse<String> criado = enviar("POST", "/api/gestor/servicos", gestor,
            "{\"nome\":\"" + SERVICO + "\",\"horarioAbertura\":\"00:00\",\"horarioFechamento\":\"23:59\","
                + "\"limiteSenhasDia\":300}");
        if (criado.statusCode() == 201) {
            return numero(criado.body(), "id");
        }
        if (criado.statusCode() != 409) {
            throw new IllegalStateException("Criar o serviço falhou: " + criado.statusCode() + " " + criado.body());
        }
        // Já existe (de uma rodada anterior ou da SCRUM-62): procura o id na lista do gestor.
        String lista = esperar(200, enviar("GET", "/api/gestor/servicos", gestor, null), "lista de serviços");
        Matcher m = Pattern.compile("\\{[^}]*\"id\"\\s*:\\s*(\\d+)[^}]*\"nome\"\\s*:\\s*\"" + SERVICO + "\"").matcher(lista);
        if (!m.find()) {
            throw new IllegalStateException("O serviço \"" + SERVICO + "\" existe, mas não está na lista do gestor.");
        }
        System.out.println("Serviço \"" + SERVICO + "\" já existia: reaproveitado (confira se o limite é de"
            + " pelo menos " + (PACIENTES + 1) + " senhas e o horário 00:00 às 23:59).");
        return Long.parseLong(m.group(1));
    }

    static void cadastrarFuncionario(String gestor, String nome, String email, String perfil, Long servicoId, int semente)
        throws Exception {
        esperar(201, enviar("POST", "/api/gestor/funcionarios", gestor,
            "{\"nome\":\"" + nome + "\",\"email\":\"" + email + "\",\"cpf\":\"" + cpfFicticio(semente)
                + "\",\"cartaoSus\":\"" + cartaoSus(semente) + "\",\"perfil\":\"" + perfil + "\",\"servicoId\":"
                + servicoId + ",\"senhaInicial\":\"" + SENHA_DAS_CONTAS + "\"}"),
            "cadastro de " + nome);
    }

    static void autocadastrar(String nome, String email, int semente) throws Exception {
        esperar(201, enviar("POST", "/pacientes/autocadastro", null,
            "{\"nome\":\"" + nome + "\",\"cpf\":\"" + cpfFicticio(semente) + "\",\"cartaoSus\":\""
                + cartaoSus(semente) + "\",\"email\":\"" + email + "\",\"senha\":\"" + SENHA_DAS_CONTAS
                + "\",\"aceiteTermo\":true}"),
            "autocadastro de " + email);
    }

    static String login(String email) throws Exception {
        String corpo = esperar(200, enviar("POST", "/auth/login", null,
            "{\"login\":\"" + email + "\",\"senha\":\"" + SENHA_DAS_CONTAS + "\"}"), "login de " + email);
        Matcher m = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"").matcher(corpo);
        if (!m.find()) {
            throw new IllegalStateException("O login de " + email + " não devolveu token.");
        }
        return m.group(1);
    }

    /** Troca o perfil do gestor no banco, como o teste de queda (SCRUM-63). */
    static void psql(String sql) throws Exception {
        Process processo = new ProcessBuilder(caminhoDoPsql(), "-h", "localhost", "-U", "filasus", "-d", "filasus",
            "-v", "ON_ERROR_STOP=1", "-c", sql)
            .inheritIO()
            .start();
        if (processo.waitFor() != 0) {
            throw new IllegalStateException("O psql falhou. Confira o banco e a senha.");
        }
    }

    /** PostgreSQL 16 ou, se não tiver, a versão instalada mais nova. -Dpsql=... escolhe outro. */
    static String caminhoDoPsql() throws IOException {
        String escolhido = System.getProperty("psql");
        if (escolhido != null) {
            return escolhido;
        }
        Path pasta = Path.of("C:\\Program Files\\PostgreSQL");
        if (!Files.isDirectory(pasta)) {
            return "psql";
        }
        try (Stream<Path> versoes = Files.list(pasta)) {
            return versoes
                .filter(v -> Files.exists(v.resolve("bin\\psql.exe")))
                .max(Comparator.comparingInt(v -> v.getFileName().toString().matches("\\d+")
                    ? Integer.parseInt(v.getFileName().toString()) : 0))
                .map(v -> v.resolve("bin\\psql.exe").toString())
                .orElse("psql");
        }
    }

    // ---------------------------------------------------------------- HTTP e dados

    static HttpResponse<String> enviar(String metodo, String caminho, String token, String json) throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(API + caminho)).timeout(Duration.ofSeconds(30));
        if (token != null) {
            pedido.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            pedido.header("Content-Type", "application/json")
                .method(metodo, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        } else {
            pedido.method(metodo, HttpRequest.BodyPublishers.noBody());
        }
        return HTTP.send(pedido.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    static String esperar(int status, HttpResponse<String> resposta, String passo) {
        if (resposta.statusCode() != status) {
            throw new IllegalStateException(passo + " falhou: " + resposta.statusCode() + " " + resposta.body());
        }
        return resposta.body();
    }

    static long numero(String json, String campo) {
        Matcher m = Pattern.compile("\"" + campo + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        if (!m.find()) {
            throw new IllegalStateException("Campo \"" + campo + "\" não encontrado em: " + json);
        }
        return Long.parseLong(m.group(1));
    }

    /** CPF fictício: 5 números da rodada + 4 da semente + os 2 dígitos verificadores. */
    static String cpfFicticio(int semente) {
        String base = RODADA + String.format("%04d", semente);
        String comPrimeiro = base + digito(base);
        return comPrimeiro + digito(comPrimeiro);
    }

    /** Dígito verificador do CPF (mesma regra do back-end). */
    static String digito(String numeros) {
        int soma = 0;
        for (int i = 0; i < numeros.length(); i++) {
            soma += (numeros.charAt(i) - '0') * (numeros.length() + 1 - i);
        }
        int resto = soma % 11;
        return resto < 2 ? "0" : String.valueOf(11 - resto);
    }

    static String cartaoSus(int semente) {
        return "701" + RODADA + String.format("%07d", semente);
    }
}
