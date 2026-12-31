# Laedt Hekate, LineageOS und Google Apps von den offiziellen Quellen, prueft sie und stellt den Inhalt der SD-Karte zusammen.
# Schreibt nur in den eigenen Ordner. Es wird kein Laufwerk formatiert oder beschrieben.
param([string]$Build = '20261220', [switch]$OhneGoogle)
$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$R = $PSScriptRoot; $D = Join-Path $R 'Downloads'; $O = Join-Path $R 'SD-Karte-Inhalt'; $P = Join-Path $R 'Pakete'; $Q = Join-Path $R 'Dateien'
function Stopp($t) { Write-Host "FEHLER: $t" -ForegroundColor Red; exit 1 }
function Lade($url, $datei, $sha) {
    $z = Join-Path $D $datei
    if ((Test-Path -LiteralPath $z) -and (Get-FileHash -LiteralPath $z).Hash -eq $sha) { Write-Host "Schon vorhanden: $datei"; return $z }
    Write-Host "Lade $datei"
    $teil = "$z.teil"
    if (-not ((Test-Path -LiteralPath $teil) -and (Get-FileHash -LiteralPath $teil).Hash -eq $sha)) {
        & curl.exe --fail --location --retry 3 --continue-at - --progress-bar --output $teil $url
        if ($LASTEXITCODE -ne 0) { Stopp "Download abgebrochen: $url  Noch einmal starten, er wird fortgesetzt. Hilft das nicht, die Datei $teil loeschen." }
    }
    if ((Get-FileHash -LiteralPath $teil).Hash -ne $sha) { Remove-Item -LiteralPath $teil; Stopp "Pruefsumme stimmt nicht: $datei. Bitte noch einmal starten." }
    Move-Item -LiteralPath $teil -Destination $z -Force; return $z
}
function Lege($von, $nach) { $z = Join-Path $O $nach; New-Item -ItemType Directory -Force (Split-Path $z) | Out-Null; Copy-Item -LiteralPath $von -Destination $z -Force }

if (-not (Test-Path (Join-Path $Q 'DMC-TV-OS-Addon.zip'))) { Stopp 'Ordner "Dateien" ist unvollstaendig. Bitte die ZIP komplett entpacken.' }
if ((New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($R))).AvailableFreeSpace -lt 4GB) { Stopp 'Mindestens 4 GB freier Speicherplatz noetig.' }
New-Item -ItemType Directory -Force $D, $P | Out-Null

# LineageOS: offizielle Liste. Nightlies verschwinden dort nach einigen Wochen, dann wird die neueste 22.2 genommen.
$alle = Invoke-RestMethod 'https://download.lineageos.org/api/v2/devices/nx_tab/builds' -UseBasicParsing
$alle = @($alle | Where-Object { $_.version -eq '22.2' } | Sort-Object date -Descending)
if (-not $alle) { Stopp 'Kein LineageOS 22.2 fuer nx_tab mehr gefunden. DMC TV OS 1.4 passt nur zu 22.2 (Android 15).' }
$los = $alle | Where-Object { $_.date.Replace('-', '') -eq $Build } | Select-Object -First 1
if (-not $los) { $los = $alle[0]; Write-Host "Version $Build gibt es nicht mehr. Nehme $($los.date). Diese Version ist mit DMC TV OS nicht getestet." -ForegroundColor Yellow }
$ordner = "nx_tab-$($los.date)"; New-Item -ItemType Directory -Force (Join-Path $D $ordner) | Out-Null
$los_datei = @{}
foreach ($n in 'boot.img', 'recovery.img', 'bl31.bin', 'bl33.bin', 'boot.scr', 'nx-plat.dtimg', 'zip') {
    $f = if ($n -eq 'zip') { $los.files | Where-Object { $_.filename -like 'lineage-22.2-*-nx_tab-signed.zip' } } else { $los.files | Where-Object { $_.filename -eq $n } }
    if (-not $f) { Stopp "LineageOS $($los.date) enthaelt $n nicht." }
    if (([Uri]$f.url).Host -notmatch '(^|\.)lineageos\.org$') { Stopp "Unerwartete Download-Adresse: $($f.url)" }
    $los_datei[$n] = Lade $f.url "$ordner\$($f.filename)" $f.sha256
}
$hekate = Lade 'https://github.com/CTCaer/hekate/releases/download/v6.5.6/hekate_ctcaer_6.5.6_Nyx_1.9.5.zip' 'hekate_ctcaer_6.5.6_Nyx_1.9.5.zip' '879d539350d830c6afb4d8f6baf5a7c604dc63c162899074e38441a663a47cf7'
if (-not $OhneGoogle) {
    $g = 'MindTheGapps-15.0.0-arm64-20260915_032013'
    $gapps = Lade "https://github.com/MindTheGapps/15.0.0-arm64/releases/download/$g/$g.zip" "$g.zip" 'e979601ef70b03d9214ea24ca7a103cb408ab102718fff38ec170a6ca03e263d'
}

if (Test-Path $O) { Remove-Item -LiteralPath $O -Recurse -Force }
Get-ChildItem -LiteralPath $P -Filter '*.zip' | Remove-Item -Force
$tmp = Join-Path $D 'hekate'; if (Test-Path $tmp) { Remove-Item -LiteralPath $tmp -Recurse -Force }
Expand-Archive -LiteralPath $hekate -DestinationPath $tmp
New-Item -ItemType Directory -Force $O | Out-Null
Copy-Item -LiteralPath (Join-Path $tmp 'bootloader') -Destination $O -Recurse
$bin = Join-Path $tmp 'hekate_ctcaer_6.5.6.bin'
Lege $bin 'payload.bin'; New-Item -ItemType Directory -Force (Join-Path $R 'RCM-Payload') | Out-Null; Copy-Item -LiteralPath $bin (Join-Path $R 'RCM-Payload\payload.bin') -Force
Lege (Join-Path $Q 'hekate_ipl.ini') 'bootloader\hekate_ipl.ini'; Lege (Join-Path $Q 'android.ini') 'bootloader\ini\android.ini'
Lege (Join-Path $Q 'hekate_ipl_autostart.ini') 'DMC\hekate_ipl_autostart.ini'
foreach ($n in 'icon_dmctvos.bmp', 'bootlogo_dmctvos.bmp') { Lege (Join-Path $Q $n) "switchroot\android\$n" }
foreach ($n in 'bl31.bin', 'bl33.bin', 'boot.scr') { Lege $los_datei[$n] "switchroot\android\$n" }
foreach ($n in 'boot.img', 'recovery.img', 'nx-plat.dtimg') { Lege $los_datei[$n] "switchroot\install\$n" }
Copy-Item -LiteralPath $los_datei['zip'] (Join-Path $P '1-LineageOS.zip')
if ($gapps) { Copy-Item -LiteralPath $gapps (Join-Path $P '2-GoogleApps.zip') }
Copy-Item -LiteralPath (Join-Path $Q 'DMC-TV-OS-Addon.zip') (Join-Path $P '3-DMC-TV-OS.zip')
Write-Host ''; Write-Host 'Fertig. Weiter mit Schritt 2 der Anleitung:' -ForegroundColor Green
Write-Host "  SD-Karte-Inhalt   Inhalt auf die FAT32-Karte kopieren"; Write-Host "  RCM-Payload       payload.bin fuer den RCM Loader"; Write-Host "  Pakete            braucht INSTALLIEREN.bat"
