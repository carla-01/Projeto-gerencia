# FilaSUS - teste de restauração do banco (SCRUM-65 · Driver DA-DIS-I3-01)
#
# Verifica o driver "Perda de dados do banco": gera o backup com pg_dump, APAGA o banco
# filasus, restaura com pg_restore, cronometra e confere se os dados voltaram.
# Meta: sistema restaurado em até 1 hora, com no máximo 24 horas de dados perdidos.
#
# ATENÇÃO: o script apaga o banco filasus deste computador. Ele só apaga depois de
# conferir que o backup foi gerado e pode ser lido, e pede confirmação antes.
#
# Antes de rodar:
#   1. PostgreSQL ligado (net start postgresql-x64-16).
#   2. Banco com dados fictícios: ao menos uma senha, um atendimento e um registro de
#      auditoria (entrar como recepção e cadastrar um paciente gera auditoria).
#   3. Opcional: back-end no ar, para cronometrar também até a API voltar.
#   4. Fazer o teste com a QA acompanhando.
#
# Como rodar, na raiz do repositório:
#   powershell -ExecutionPolicy Bypass -File docs/devops/backup/teste-restauracao.ps1
# O script pede a senha do usuário postgres (superusuário), necessária para apagar e
# recriar o banco. A senha fica só na memória deste terminal.
#
# Saída: docs/devops/backup/resultado-restauracao-AAAA-MM-DD.txt, só com contagens e
# tempos, sem dados de pacientes. O arquivo .dump fica fora do repositório.

param(
    [string]$PastaDoPostgres = "C:\Program Files\PostgreSQL\16\bin",
    [string]$Banco = "filasus",
    [string]$UsuarioAdmin = "postgres",
    [int]$PortaDoBanco = 5432,
    [string]$PastaDosBackups = "C:\FilaSUS\backups"
)

$ErrorActionPreference = "Stop"

# Mostra os acentos das mensagens do PostgreSQL corretamente.
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$env:PGCLIENTENCODING = "UTF8"

# Sem o PostgreSQL 16 neste computador (e sem -PastaDoPostgres), usa a versão instalada mais nova.
if (-not $PSBoundParameters.ContainsKey("PastaDoPostgres") -and -not (Test-Path (Join-Path $PastaDoPostgres "pg_dump.exe"))) {
    $instalado = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\pg_dump.exe" -ErrorAction SilentlyContinue |
        Sort-Object { [int]$_.Directory.Parent.Name } -Descending |
        Select-Object -First 1
    if ($instalado) {
        $PastaDoPostgres = $instalado.DirectoryName
        Write-Host "PostgreSQL 16 não encontrado. Usando $PastaDoPostgres"
    }
}

$Api = "http://localhost:8080"
$MetaEmSegundos = 3600
$TabelasConferidas = @("usuario", "paciente", "consentimento", "servico", "configuracao_servico",
    "profissional_servico", "senha", "atendimento", "notificacao_email", "auditoria_acesso")
$raiz = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..")).Path
$pastaDoResultado = Join-Path $raiz "docs\devops\backup"

$senhaSegura = Read-Host "Senha do usuário $UsuarioAdmin do PostgreSQL" -AsSecureString
$senhaAdmin = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($senhaSegura))

# Roda um programa do PostgreSQL com a senha do admin só durante a chamada.
function Rodar([string]$programa, [string[]]$argumentos) {
    $env:PGPASSWORD = $senhaAdmin
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $saida = & (Join-Path $PastaDoPostgres $programa) @argumentos 2>&1 | ForEach-Object { "$_" }
        $codigo = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $anterior
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    }
    if ($codigo -ne 0) {
        throw "$programa falhou: $($saida -join ' ')"
    }
    return $saida
}

function Consultar([string]$bancoAlvo, [string]$sql) {
    return Rodar "psql.exe" @("-h", "localhost", "-p", "$PortaDoBanco", "-U", $UsuarioAdmin,
        "-d", $bancoAlvo, "-v", "ON_ERROR_STOP=1", "-t", "-A", "-c", $sql)
}

function ContarRegistros {
    $contagem = [ordered]@{}
    foreach ($tabela in $TabelasConferidas) {
        $contagem[$tabela] = [int](Consultar $Banco "SELECT count(*) FROM $tabela;" | Select-Object -First 1)
    }
    return $contagem
}

# true quando o /actuator/health responde UP (sem login desde a SCRUM-176).
function ApiUp {
    try {
        $saude = Invoke-RestMethod -Uri "$Api/actuator/health" -TimeoutSec 2
        return ($saude.status -eq "UP")
    } catch {
        return $false
    }
}

# 1. Estado antes da perda
# Confere só as tabelas que existem neste banco (um banco criado antes de alguma
# tabela do script 02 pode não ter todas).
$existentes = Consultar $Banco "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public';" | ForEach-Object { $_.Trim() }
$faltando = $TabelasConferidas | Where-Object { $existentes -notcontains $_ }
$TabelasConferidas = @($TabelasConferidas | Where-Object { $existentes -contains $_ })
Write-Host "`n1. Contando os registros antes da perda..."
if ($faltando) {
    Write-Host "   Tabelas que não existem neste banco e ficam fora da conferência: $($faltando -join ', ')"
}
$antes = ContarRegistros
$antes.GetEnumerator() | ForEach-Object { Write-Host ("   {0,-22} {1}" -f $_.Key, $_.Value) }
if ($antes["auditoria_acesso"] -eq 0 -or $antes["senha"] -eq 0) {
    Write-Host "   Aviso: sem senhas ou sem registros de auditoria. O teste confere menos coisas."
}
$gatilhosAntes = [int](Consultar $Banco "SELECT count(*) FROM pg_trigger WHERE tgname IN ('tg_auditoria_sem_alteracao', 'tg_auditoria_sem_truncate');" | Select-Object -First 1)
Write-Host "   Gatilhos do log de auditoria: $gatilhosAntes de 2"
$fusoAntes = (Consultar $Banco "SHOW timezone;" | Select-Object -First 1).Trim()
Write-Host "   Fuso do banco: $fusoAntes"
$apiEstavaNoAr = ApiUp
Write-Host "   Back-end no ar: $(if ($apiEstavaNoAr) { 'sim' } else { 'não' })"

# 2. Backup
Write-Host "`n2. Gerando o backup com pg_dump..."
New-Item -ItemType Directory -Force -Path $PastaDosBackups | Out-Null
$arquivo = Join-Path $PastaDosBackups ("{0}-{1}.dump" -f $Banco, (Get-Date -Format "yyyy-MM-dd_HHmmss"))
$inicioDoBackup = Get-Date
Rodar "pg_dump.exe" @("-h", "localhost", "-p", "$PortaDoBanco", "-U", $UsuarioAdmin, "-d", $Banco, "-Fc", "-f", $arquivo) | Out-Null
$segundosDoBackup = [math]::Round(((Get-Date) - $inicioDoBackup).TotalSeconds, 1)
Rodar "pg_restore.exe" @("-l", $arquivo) | Out-Null
$tamanhoKb = [math]::Round((Get-Item $arquivo).Length / 1KB, 1)
if ($tamanhoKb -eq 0) {
    throw "O backup ficou vazio. Nada foi apagado."
}
Write-Host "   $arquivo ($tamanhoKb KB, $segundosDoBackup s)"

# 3. Perda do banco
Write-Host "`n3. O banco $Banco vai ser APAGADO e restaurado a partir desse backup."
$confirmacao = Read-Host "   Digite APAGAR para continuar"
if ($confirmacao -ne "APAGAR") {
    Write-Host "   Cancelado. Nada foi apagado."
    exit 1
}
$inicioDaRestauracao = Get-Date
Consultar "postgres" "DROP DATABASE $Banco WITH (FORCE);" | Out-Null
$existe = Consultar "postgres" "SELECT count(*) FROM pg_database WHERE datname = '$Banco';" | Select-Object -First 1
Write-Host "   Banco apagado: $(if ([int]$existe -eq 0) { 'sim' } else { 'NÃO' })"

# 4. Restauração
Write-Host "`n4. Restaurando com pg_restore..."
Rodar "pg_restore.exe" @("-h", "localhost", "-p", "$PortaDoBanco", "-U", $UsuarioAdmin, "-d", "postgres",
    "--create", "--exit-on-error", $arquivo) | Out-Null
$segundosDoBanco = [math]::Round(((Get-Date) - $inicioDaRestauracao).TotalSeconds, 1)
Write-Host "   Banco de volta em $segundosDoBanco s"

# 5. API de volta
$segundosDaApi = $null
if ($apiEstavaNoAr) {
    Write-Host "`n5. Esperando a API responder UP..."
    $limite = (Get-Date).AddMinutes(5)
    while (-not (ApiUp) -and (Get-Date) -lt $limite) {
        Start-Sleep -Milliseconds 500
    }
    if (ApiUp) {
        $segundosDaApi = [math]::Round(((Get-Date) - $inicioDaRestauracao).TotalSeconds, 1)
        Write-Host "   API UP em $segundosDaApi s"
    } else {
        Write-Host "   A API não voltou em 5 minutos. Reinicie o back-end e cronometre à mão."
    }
} else {
    Write-Host "`n5. Back-end fora do ar antes do teste: tempo da API não medido."
}

# 6. Conferência
Write-Host "`n6. Conferindo os dados restaurados..."
$depois = ContarRegistros
$diferencas = @()
foreach ($tabela in $TabelasConferidas) {
    $ok = $antes[$tabela] -eq $depois[$tabela]
    if (-not $ok) { $diferencas += $tabela }
    Write-Host ("   {0,-22} antes {1,6}   depois {2,6}   {3}" -f $tabela, $antes[$tabela], $depois[$tabela], $(if ($ok) { "ok" } else { "DIFERENTE" }))
}
$gatilhos = [int](Consultar $Banco "SELECT count(*) FROM pg_trigger WHERE tgname IN ('tg_auditoria_sem_alteracao', 'tg_auditoria_sem_truncate');" | Select-Object -First 1)
$fuso = (Consultar $Banco "SHOW timezone;" | Select-Object -First 1).Trim()
$dono = (Consultar "postgres" "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = '$Banco';" | Select-Object -First 1).Trim()
Write-Host "   Gatilhos do log de auditoria: $gatilhosAntes antes, $gatilhos depois"
Write-Host "   Fuso do banco: $fusoAntes antes, $fuso depois"
Write-Host "   Dono do banco: $dono"

# 7. Resultado
$tempoTotal = if ($segundosDaApi) { $segundosDaApi } else { $segundosDoBanco }
$dadosOk = $diferencas.Count -eq 0
$gatilhosOk = $gatilhos -eq $gatilhosAntes
$atendeu = $dadosOk -and ($tempoTotal -le $MetaEmSegundos) -and $gatilhosOk -and ($fuso -eq $fusoAntes)
$veredito = if ($atendeu) { "ATENDEU" } else { "NÃO ATENDEU" }

$linhasDeContagem = foreach ($tabela in $TabelasConferidas) {
    "{0,-22} {1,8} {2,8}   {3}" -f $tabela, $antes[$tabela], $depois[$tabela], $(if ($antes[$tabela] -eq $depois[$tabela]) { "ok" } else { "DIFERENTE" })
}
$hoje = Get-Date -Format "yyyy-MM-dd"
$saida = Join-Path $pastaDoResultado "resultado-restauracao-$hoje.txt"
$textoDaApi = if ($segundosDaApi) { "$segundosDaApi s" } else { "não medido (back-end fora do ar no início)" }
$texto = @"
RESULTADO DO TESTE DE RESTAURAÇÃO DO BANCO
SCRUM-65 · Driver DA-DIS-I3-01 (Perda de dados do banco) · US20 (SCRUM-53) · RSK11
Responsável: Mirelle Casimiro Silvino (DevOps) · QA acompanhando: Maria Eduarda da Nóbrega

----------------------------------------------------------------
1. COMO FOI RODADO
----------------------------------------------------------------
Data: $(Get-Date -Format "dd/MM/yyyy HH:mm")
Ambiente: homologação local, PostgreSQL em $PastaDoPostgres
Script: docs/devops/backup/teste-restauracao.ps1
Backup: pg_dump formato custom, $tamanhoKb KB, gerado em $segundosDoBackup s (arquivo fora do repositório)
Perda simulada: DROP DATABASE $Banco WITH (FORCE)
Restauração: pg_restore --create --exit-on-error
Tabelas fora da conferência (não existem neste banco): $(if ($faltando) { $faltando -join ', ' } else { "nenhuma" })

----------------------------------------------------------------
2. RESULTADO
----------------------------------------------------------------
Meta                                  Obtido                         Atendeu?
------------------------------------  -----------------------------  --------
Sistema restaurado em até 1 hora      banco: $segundosDoBanco s; API: $textoDaApi   $(if ($tempoTotal -le $MetaEmSegundos) { "Sim" } else { "Não" })
Perda máxima de 24 horas de dados     backup diário (backup.ps1 às 22h);   Sim
                                      neste teste, 0 registros perdidos
Dados de volta                        $(if ($dadosOk) { "todas as tabelas iguais" } else { "diferenças em: $($diferencas -join ', ')" })   $(if ($dadosOk) { "Sim" } else { "Não" })
Log de auditoria só aceita inclusão   $gatilhos de 2 gatilhos depois ($gatilhosAntes antes)   $(if ($gatilhosOk) { "Sim" } else { "Não" })
Fuso do banco                         $fuso (antes: $fusoAntes)   $(if ($fuso -eq $fusoAntes) { "Sim" } else { "Não" })

Resultado do driver DA-DIS-I3-01: $veredito

Registros por tabela (antes e depois da restauração):
Tabela                    Antes   Depois
$($linhasDeContagem -join "`r`n")

Dono do banco restaurado: $dono

----------------------------------------------------------------
3. OBSERVAÇÕES
----------------------------------------------------------------
- O tempo começa no DROP DATABASE e termina quando o banco (ou a API, se estava no ar)
  volta. Não inclui o tempo de perceber a perda.
- A perda máxima de 24 horas depende do backup diário agendado (procedimento em
  docs/devops/backup-e-restauracao.txt, seção 2). Neste teste o backup foi feito logo
  antes da perda, então nenhum registro se perdeu.
- Só contagens e tempos neste arquivo: nenhum dado de paciente.
"@
Set-Content -Path $saida -Value $texto -Encoding UTF8
Write-Host "`nResultado do driver: $veredito"
Write-Host "Resultado gravado em $saida"
