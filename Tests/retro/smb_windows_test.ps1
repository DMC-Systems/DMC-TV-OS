$ErrorActionPreference='Stop'
function T($n,$b){ $w=[Diagnostics.Stopwatch]::StartNew(); try { $r=& $b; "{0}: {1} ({2} ms)" -f $n,($r -join ' | '),$w.ElapsedMilliseconds } catch { "{0}: FEHLER {1}" -f $n,$_.Exception.Message } }
T 'falsches Passwort' { & $env:ComSpec /c 'net use \\127.0.0.1\RetroDMC falsch /user:retro /persistent:no /TCPPORT:14450' }
T 'verbinden' { & $env:ComSpec /c 'net use \\127.0.0.1\RetroDMC Test-1234 /user:retro /persistent:no /TCPPORT:14450' }
$p='\\127.0.0.1\RetroDMC'
# 
T 'Freigaben' { & $env:ComSpec /c 'net view \\127.0.0.1 /all' }
T 'mkdir' { New-Item -ItemType Directory -Force "$p\ROMs\NES" | % Name }
T 'schreiben' { Set-Content "$p\ROMs\NES\Übung ä (Europe).txt" 'Hallo Welt' -Encoding utf8; Get-Content "$p\ROMs\NES\Übung ä (Europe).txt" -Encoding utf8 }
$f="$env:TEMP\dmc_smb_test.bin"; $b=New-Object byte[] 120MB; (New-Object Random 1).NextBytes($b); [IO.File]::WriteAllBytes($f,$b)
T 'kopieren hin' { Copy-Item $f "$p\gross.bin"; (Get-Item "$p\gross.bin").Length }
T 'kopieren zurueck' { Copy-Item "$p\gross.bin" "$f.2"; (Get-FileHash $f).Hash -eq (Get-FileHash "$f.2").Hash }
T 'umbenennen' { Rename-Item "$p\gross.bin" 'neu.bin'; Move-Item "$p\neu.bin" "$p\ROMs\NES\neu.bin"; (Get-ChildItem "$p\ROMs\NES").Name }
T 'Ordner nicht leer' { [IO.Directory]::Delete("$p\ROMs\NES") }
T 'loeschen' { Remove-Item "$p\ROMs\NES\neu.bin"; Test-Path "$p\ROMs\NES\neu.bin" }
T '300 Dateien' { 1..300 | % { [IO.File]::WriteAllText("$p\ROMs\NES\f$_.nes","x$_") }; (Get-ChildItem "$p\ROMs\NES").Count }
T 'filter' { (Get-ChildItem "$p\ROMs\NES" -Filter 'f29?.nes').Count }
T 'ausbrechen' { Get-ChildItem "$p\..\..\" -ErrorAction Stop | % Name }
T 'Platz' { & $env:ComSpec /c 'dir \\127.0.0.1\RetroDMC' | select -Last 1 }
T 'rekursiv weg' { Remove-Item "$p\ROMs" -Recurse -Force; (Get-ChildItem $p).Count }
Remove-Item $f,"$f.2"
& $env:ComSpec /c 'net use \\127.0.0.1\RetroDMC /delete /y'
