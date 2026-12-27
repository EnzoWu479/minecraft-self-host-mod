<#
.SYNOPSIS
Compila o mod neste PC, cria a tag, publica os jars em um release do GitHub e, se a landing page mudou, atualiza o site.

.DESCRIPTION
Sem informar a versão, aumenta o último número da última tag: v0.1.0 vira v0.1.1.

.EXAMPLE
.\scripts\release.ps1 -DryRun
Compila e mostra o que seria publicado, sem mudar nada.

.EXAMPLE
.\scripts\release.ps1
Publica a próxima versão.

.EXAMPLE
.\scripts\release.ps1 0.2.0
Publica uma versão escolhida, para mudanças maiores.
#>
param(
	[Parameter(Position = 0)][ValidatePattern('^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$')][string]$Version,
	# Só compila e mostra o resultado.
	[switch]$DryRun,
	# Cria o release como rascunho, visível só para você.
	[switch]$Draft,
	# Não pergunta antes de publicar.
	[switch]$Yes
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$root = Split-Path $PSScriptRoot
$properties = Join-Path $root 'gradle.properties'
$libs = Join-Path $root 'build\libs'

function Invoke-Native([string]$Program, [string[]]$Arguments) {
	& $Program @Arguments
	if ($LASTEXITCODE -ne 0) { throw "Falhou: $Program $($Arguments -join ' ')" }
}

# Runs a command only to learn whether it succeeds.
function Test-Native([scriptblock]$Command) {
	$ErrorActionPreference = 'Continue' # otherwise Windows PowerShell turns stderr into an exception
	& $Command *> $null
	return $LASTEXITCODE -eq 0
}

function Write-Text([string]$Path, [string]$Text) {
	[IO.File]::WriteAllText($Path, $Text, [Text.UTF8Encoding]::new($false))
}

# Reads what a jar declares about itself, so the notes cannot disagree with the file.
function Read-ModInfo([string]$Jar) {
	Add-Type -AssemblyName System.IO.Compression.FileSystem
	$zip = [IO.Compression.ZipFile]::OpenRead($Jar)
	try {
		$reader = [IO.StreamReader]::new($zip.GetEntry('fabric.mod.json').Open())
		return $reader.ReadToEnd() | ConvertFrom-Json
	} finally {
		$zip.Dispose()
	}
}

# The version after the latest tag, or the unfinished one when an earlier run tagged this commit but did not publish it.
function Get-NextVersion {
	$pattern = '^v\d+\.\d+\.\d+$'
	$here = git tag --points-at HEAD --sort=-v:refname | Where-Object { $_ -match $pattern } | Select-Object -First 1
	if ($here -and -not $DryRun) {
		if (Test-Native { gh release view $here }) { throw "Nada novo para publicar: o commit atual já é o release $here." }
		return $here.Substring(1)
	}
	$latest = git tag --list 'v*' --sort=-v:refname | Where-Object { $_ -match $pattern } | Select-Object -First 1
	if (-not $latest) { return '0.1.0' }
	$number = [version]$latest.Substring(1)
	return "$($number.Major).$($number.Minor).$($number.Build + 1)"
}

# Whether HEAD has the same page as the last successful deploy. When in doubt, no: an extra deploy does no harm.
# The list of releases does not count, because the page refreshes it in the browser.
function Test-PageUpToDate {
	$deployed = gh run list --workflow pages.yml --status success --limit 1 --json headSha --jq '.[].headSha'
	if ($LASTEXITCODE -ne 0 -or -not $deployed) { return $false }
	return Test-Native { git diff --quiet $deployed HEAD -- landing-page .github/workflows/pages.yml }
}

function Assert-ReadyToPublish {
	if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Instale o GitHub CLI: https://cli.github.com' }
	if (-not (Test-Native { gh auth status })) { throw 'Entre no GitHub primeiro: gh auth login' }
	if (git status --porcelain) { throw 'Há mudanças sem commit. Faça o commit antes do release.' }

	$script:branch = git branch --show-current
	if ($branch -ne 'master') { throw "O release sai da master, e você está em '$branch'." }
	Invoke-Native git @('fetch', '--quiet', '--tags', 'origin')
	if ([int](git rev-list --count "HEAD..origin/$branch") -gt 0) { throw 'O GitHub tem commits que você não tem. Rode git pull.' }
}

function Assert-NewRelease {
	if (Test-Native { gh release view $tag }) { throw "O release $tag já existe." }
	$script:tagged = Test-Native { git rev-parse --verify --quiet "refs/tags/$tag" }
	if ($tagged -and (git rev-parse "$tag^{commit}") -ne (git rev-parse HEAD)) {
		throw "A tag $tag já existe em outro commit. Use outra versão."
	}
}

Push-Location $root
$originalProperties = [IO.File]::ReadAllText($properties)
$oldJavaOptions = $env:JAVA_TOOL_OPTIONS
$keepVersion = $false
try {
	$branch = ''
	$tagged = $false
	if ($DryRun) {
		if (-not (Test-Native { git fetch --quiet --tags origin })) { Write-Warning 'Sem acesso ao GitHub: usando só as tags deste PC.' }
	} else {
		Assert-ReadyToPublish
	}
	$next = if ($Version) { $Version } else { Get-NextVersion }
	$tag = "v$next"
	if (-not $DryRun) { Assert-NewRelease }

	Write-Host "== Compilando $next" -ForegroundColor Cyan
	$newProperties = $originalProperties -replace '(?m)^version=[^\r\n]*', "version=$next"
	if ($newProperties -cne $originalProperties) { Write-Text $properties $newProperties }
	if (Test-Path $libs) { Get-ChildItem $libs -Filter 'selfhost-worlds-*.jar' | Remove-Item }
	# Java cannot open its internal sockets when the user's temp folder has a shortened name (ABCDEF~1).
	$sockets = Join-Path $root '.gradle\tmp'
	New-Item -ItemType Directory -Force $sockets | Out-Null
	$env:JAVA_TOOL_OPTIONS = "$oldJavaOptions `"-Djdk.net.unixdomain.tmpdir=$sockets`"".Trim()
	Invoke-Native (Join-Path $root 'gradlew.bat') @('build', '--console=plain')

	$modules = @(Get-ChildItem (Join-Path $root 'minecraft') -Directory | Where-Object { Test-Path (Join-Path $_.FullName 'build.gradle') })
	$jars = @($modules | ForEach-Object { Join-Path $libs "selfhost-worlds-$next+$($_.Name).jar" })
	$missing = @($jars | Where-Object { -not (Test-Path $_) })
	if ($missing) { throw "Jars que faltaram: $($missing -join ', ')" }

	$previous = git tag --list 'v*' --merged HEAD --sort=-v:refname | Where-Object { $_ -ne $tag } | Select-Object -First 1
	$range = if ($previous) { "$previous..HEAD" } else { 'HEAD' }
	$changes = git log $range --no-merges '--pretty=format:- %s' | Where-Object { $_ -notmatch '^- chore: release ' }
	$rows = $jars | ForEach-Object {
		$info = Read-ModInfo $_
		if ($info.version -ne [IO.Path]::GetFileNameWithoutExtension($_).Substring('selfhost-worlds-'.Length)) {
			throw "$_ declara a versão $($info.version)."
		}
		# "~26.2" and ">=26.4 <26.5" both mean that version and its patches.
		$game = $info.depends.minecraft -replace '^(?:~|>=)(\S+).*$', '$1.x'
		"| $game | ``$(Split-Path $_ -Leaf)`` |"
	}
	$notes = (@('Baixe o jar da sua versão do Minecraft e coloque na pasta `mods`, junto com a [Fabric API](https://modrinth.com/mod/fabric-api).',
		'O grupo inteiro precisa usar a mesma versão do jogo.', '', '| Minecraft | Arquivo |', '|---|---|') + $rows +
		@('', '## Mudanças', '') + $changes) -join "`n"

	Write-Host "`n== Release $tag" -ForegroundColor Cyan
	Write-Host $notes
	if ($DryRun) {
		Write-Host "`nSimulação: nada foi publicado. Os jars estão em $libs" -ForegroundColor Yellow
		return
	}
	if (-not $Yes -and (Read-Host "`nCriar a tag $tag e publicar no GitHub? (s/n)") -notmatch '^(s|sim)$') {
		Write-Host 'Cancelado: nada foi publicado.' -ForegroundColor Yellow
		return
	}

	if (git status --porcelain -- gradle.properties) {
		Invoke-Native git @('commit', '--quiet', '-m', "chore: release $tag", '--', 'gradle.properties')
	}
	$keepVersion = $true
	if (-not $tagged) { Invoke-Native git @('tag', '-a', $tag, '-m', "Self-Host Worlds $next") }
	# Both or neither, so GitHub never has a tag whose commit is not on the branch.
	Invoke-Native git @('push', '--atomic', 'origin', $branch, "refs/tags/$tag")

	$notesFile = Join-Path $root 'build\release-notes.md'
	Write-Text $notesFile $notes
	$arguments = @('release', 'create', $tag) + $jars + @('--verify-tag', '--title', "Self-Host Worlds $next", '--notes-file', $notesFile)
	if ($Draft) { $arguments += '--draft' }
	if ($next.Contains('-')) { $arguments += '--prerelease' }
	Invoke-Native gh $arguments
	Write-Host "Release $tag publicado." -ForegroundColor Green

	# The release is already out, so a problem with the page is only a warning.
	if ($Draft) {
		Write-Host 'Rascunho: a landing page não foi publicada.' -ForegroundColor Yellow
	} elseif (Test-PageUpToDate) {
		Write-Host 'A landing page não mudou desde a última publicação: nada a publicar nela.' -ForegroundColor Green
	} elseif (Test-Native { gh workflow run pages.yml --ref $branch }) {
		Write-Host 'Landing page sendo publicada. Acompanhe com: gh run list --workflow pages.yml' -ForegroundColor Green
	} else {
		Write-Warning "A landing page não foi publicada. Tente de novo com: gh workflow run pages.yml --ref $branch"
	}
} catch {
	Write-Host "`nERRO: $($_.Exception.Message)" -ForegroundColor Red
	if ($keepVersion) { Write-Host 'Depois de resolver, rode o mesmo comando de novo: ele continua de onde parou.' }
	exit 1
} finally {
	if (-not $keepVersion) { Write-Text $properties $originalProperties }
	$env:JAVA_TOOL_OPTIONS = $oldJavaOptions
	Pop-Location
}
