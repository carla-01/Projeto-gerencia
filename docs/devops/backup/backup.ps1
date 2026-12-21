# FilaSUS - backup diário do banco (SCRUM-65 · Driver DA-DIS-I3-01)
#
# Gera um backup do banco filasus com pg_dump (formato custom), confere se o arquivo
# pode ser lido pelo pg_restore e guarda só os 7 backups mais recentes.
# Procedimento completo em docs/devops/backup-e-restauracao.txt.
#
# Como rodar, na raiz do repositório:
#   powershell -ExecutionPolicy Bypass -File docs/devops/backup/backup.ps1
# Sem o pgpass.conf (ver o procedimento), o pg_dump pede a senha do usuário filasus.
#
# Os backups ficam fora do repositório (C:\FilaSUS\backups). Nunca copie um .dump
# para dentro do repositório: ele tem dados pessoais.

param(
    [string]$PastaDoPostgres = "C:\Program Files\PostgreSQL\16\bin",
    [string]$Banco = "filasus",
    [string]$UsuarioDoBanco = "filasus",
    [int]$PortaDoBanco = 5432,
    [string]$PastaDosBackups = "C:\FilaSUS\backups",
    [int]$Manter = 7
)

$ErrorActionPreference = "Stop"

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
$pgDump = Join-Path $PastaDoPostgres "pg_dump.exe"
$pgRestore = Join-Path $PastaDoPostgres "pg_restore.exe"

New-Item -ItemType Directory -Force -Path $PastaDosBackups | Out-Null
$arquivo = Join-Path $PastaDosBackups ("{0}-{1}.dump" -f $Banco, (Get-Date -Format "yyyy-MM-dd_HHmmss"))

$inicio = Get-Date
& $pgDump -h localhost -p $PortaDoBanco -U $UsuarioDoBanco -d $Banco -Fc -f $arquivo
if ($LASTEXITCODE -ne 0) {
    throw "O pg_dump falhou. Confira se o PostgreSQL está ligado e a senha do usuário $UsuarioDoBanco."
}
$segundos = [math]::Round(((Get-Date) - $inicio).TotalSeconds, 1)

# O backup só vale se o pg_restore consegue ler o índice dele.
& $pgRestore -l $arquivo | Out-Null
if ($LASTEXITCODE -ne 0 -or (Get-Item $arquivo).Length -eq 0) {
    throw "O backup $arquivo está vazio ou não pode ser lido."
}

$tamanhoKb = [math]::Round((Get-Item $arquivo).Length / 1KB, 1)
Write-Host "Backup gerado: $arquivo ($tamanhoKb KB, $segundos s)"

# Guarda só os mais recentes.
$antigos = Get-ChildItem $PastaDosBackups -Filter "$Banco-*.dump" |
    Sort-Object LastWriteTime -Descending |
    Select-Object -Skip $Manter
foreach ($velho in $antigos) {
    Remove-Item $velho.FullName
    Write-Host "Backup antigo apagado: $($velho.Name)"
}
