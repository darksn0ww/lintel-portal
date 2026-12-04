# Lintel for Facebook Portal, setup for Windows: connect to a Portal with adb, install the app, make it
# the home screen and, if you like, remove Facebook apps you don't use. Needs nothing but Windows
# PowerShell; it offers to fetch adb. This script has NOT been tried on Windows yet (setup.sh has).
#
#   irm <address of this script> | iex
#
# Optional, set before running: $env:TVD_APK = 'my-build.apk'; $env:TVD_CONFIG = 'config.json'

& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue' # the progress bar makes downloads very slow
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

    $Release = 'https://github.com/darksn0ww/lintel-portal/releases/latest/download'
    # SHA-256 of the certificate that signs published releases (also in the README).
    $Signer = '968e4cb1a2a7f0c2831ac7c7f014c34a99d87559e0bc61ff30a6a5aad8943a39'
    $Pkg = 'io.github.darksn0ww.lintel'
    $Listener = "$Pkg/$Pkg.MediaListener"
    $base = if ($env:LOCALAPPDATA) { $env:LOCALAPPDATA } else { $HOME }
    $Cache = Join-Path $base 'lintel-portal'
    $here = (Get-Location).ProviderPath
    # Facebook apps that run in the background and that most people never open. Taken away for you only
    # ("pm uninstall -k --user 0"): their data stays and restore.txt brings them back. Google's services,
    # the setup app and system updates are never touched.
    $Debloat = [ordered]@{
        'com.facebook.aloha.app.whatsapp'    = 'WhatsApp'
        'com.facebook.aloha.app.messenger'   = 'Messenger'
        'com.facebook.aloha.app.portalfeed'  = 'Portal feed (news and social)'
        'com.facebook.aloha.app.storytime'   = 'Story Time'
        'com.facebook.aloha.app.photobooth'  = 'Photo Booth'
        'com.facebook.aloha.app.cameraeditor' = 'Camera editor'
        'com.facebook.alohaapps.contacts'    = 'Contacts (and so video calls)'
        'com.facebook.portal.aiservice'      = 'AI service (Hey Portal and Smart Camera; the biggest saving)'
        'com.android.quicksearchbox'         = 'Search box'
        'com.android.traceur'                = 'System tracing'
        'com.facebook.alohaapps.bugreporter' = 'Bug reporter'
    }

    # ---------- Looks (ASCII only: "irm | iex" can garble anything else) ----------
    $script:StepNumber = 0
    $Steps = 7
    $Rule = '-' * 48
    function Step($title) {
        $script:StepNumber++
        Write-Host "`n$Rule" -ForegroundColor DarkGray
        Write-Host " Step $script:StepNumber of $Steps  " -ForegroundColor Cyan -NoNewline
        Write-Host $title -ForegroundColor White
    }
    function Ok($text) { Write-Host "  [OK] $text" -ForegroundColor Green }
    function Warn($text) { Write-Host "  ! $text" -ForegroundColor Yellow }
    function Say($text) { Write-Host $text }
    function Ask($question, $default = '') {
        $suffix = if ($default) { " [$default]" } else { '' }
        $answer = Read-Host "$question$suffix"
        if ([string]::IsNullOrWhiteSpace($answer)) { return $default }
        return $answer.Trim()
    }
    function Yes-No($question, $default = 'y') {
        $answer = Ask "$question (y/n)" $default
        return $answer -match '^[Yy]'
    }

    Write-Host "`n  Lintel for Portal  setup" -ForegroundColor Cyan
    Write-Host $Rule -ForegroundColor DarkGray
    Say "  A calm, touch-friendly home screen for your Facebook Portal. You need this`n  computer once: afterwards, settings and updates are handled on the Portal.`n  Everything is backed up before it changes."

    # ---------- adb ----------
    Step 'adb (Google''s Android tool)'
    $adb = $null
    foreach ($c in @((Get-Command adb -ErrorAction SilentlyContinue).Source, (Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'), (Join-Path $Cache 'platform-tools\adb.exe'))) {
        if ($c -and (Test-Path $c)) { $adb = $c; break }
    }
    if (-not $adb) {
        Say "  adb isn't installed. It can be downloaded from Google into $Cache`n  (licence: https://developer.android.com/studio/terms)."
        if (-not (Yes-No '  Download it?')) { throw 'Install adb, then run this again.' }
        New-Item -ItemType Directory -Force -Path $Cache | Out-Null
        $zip = Join-Path $Cache 'platform-tools.zip'
        Invoke-WebRequest -UseBasicParsing 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
        Expand-Archive -Force $zip -DestinationPath $Cache
        Remove-Item $zip
        $adb = Join-Path $Cache 'platform-tools\adb.exe'
    }
    Ok "Using $adb"
    function Adb { & $adb @args 2>&1 | ForEach-Object { "$_" } }
    function Portal { Adb -s $script:Serial shell @args }

    # ---------- Connect ----------
    Step 'Connect the Portal'
    Say "  Plug the Portal into this computer with a USB cable and turn on USB debugging on the Portal`n  (Settings > About: tap the build number seven times, then Developer options > USB debugging).`n  Choose ""Allow"" on the Portal's screen when it asks about this computer.`n  Already set up Wi-Fi debugging? Type the Portal's address instead, e.g. 192.168.1.50:5555"
    $script:Serial = $null
    while (-not $script:Serial) {
        $devices = @(Adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split "`t")[0] })
        if ($devices.Count -eq 1) { $script:Serial = $devices[0]; break }
        if ($devices.Count -gt 1) {
            Say "  More than one device is connected: $($devices -join ', ')"
            $script:Serial = Ask '  Which one (copy its name)'
            break
        }
        $pick = Ask '  No device found. Plug it in and press Enter, or type an address to connect over Wi-Fi'
        if ($pick -match '^[A-Za-z0-9.:-]+$') {
            if ($pick -notmatch ':') { $pick = "${pick}:5555" }
            Adb connect $pick | Out-Null
            $script:Serial = $pick
        }
    }
    $connected = $false
    for ($i = 0; $i -lt 12; $i++) {
        $state = (Adb -s $script:Serial get-state) -join ''
        if ($state -eq 'device') { $connected = $true; break }
        if ($state -match 'unauthorized') { Say '  Choose "Allow" on the Portal (tick "Always allow from this computer")...' }
        Start-Sleep -Seconds 2
    }
    if (-not $connected) { throw "Couldn't connect to $($script:Serial). Check the cable and that USB debugging is on. Nothing was changed." }
    $maker = (Portal getprop ro.product.manufacturer) -join ''
    $model = (Portal getprop ro.product.model) -join ''
    $sdk = [int](((Portal getprop ro.build.version.sdk) -join '') -replace '\D', '0')
    if ($sdk -gt 0 -and $sdk -lt 28) { throw "This device's Android is too old (Lintel needs Android 9 or later). Nothing was changed." }
    if ($maker -notin @('Facebook', 'Meta')) {
        Warn "This doesn't look like a Facebook Portal ($maker $model). This version is made for the Portal's touch screen; for a TV use Lintel itself: https://github.com/darksn0ww/lintel"
        if (-not (Yes-No 'Carry on anyway?' 'n')) { throw 'Nothing was changed.' }
    }
    Ok "Connected to $model."

    # ---------- Back up ----------
    Step 'Back up'
    $backup = Join-Path $here ("lintel-backup-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
    New-Item -ItemType Directory -Path $backup | Out-Null
    $restore = Join-Path $backup 'restore.txt'
    $lines = @("# To put the Portal back, connect with: adb connect $($script:Serial) (or plug it in)", '# then run the lines below. The first removes Lintel, its settings and sign-ins.', "adb uninstall $Pkg")
    foreach ($item in 'secure:enabled_notification_listeners', 'secure:screensaver_enabled', 'system:screen_off_timeout') {
        $ns, $name = $item -split ':'
        $value = (Portal settings get $ns $name) -join ''
        if ($value -eq 'null') { $lines += "adb shell settings delete $ns $name" }
        elseif ($value) { $lines += "adb shell ""settings put $ns $name '$value'""" }
    }
    $lines | Set-Content -Path $restore
    Portal pm list packages | Set-Content -Path (Join-Path $backup 'packages.txt')
    Ok "Saved to $backup"
    Warn "It can hold your tokens and private links. Don't share or sync it."

    # Fails unless the APK has a v2 signature (which every supported Android checks) with the published
    # certificate, and any v3 or v3.1 entry names the same one. It reads the APK Signing Block; Android
    # itself checks, at install, that the signature matches that certificate.
    function Test-Signer($path) {
        try {
            $b = [IO.File]::ReadAllBytes($path)
            function U32($at) { [long][BitConverter]::ToUInt32($b, [int]$at) }
            function U64($at) { [long][BitConverter]::ToUInt64($b, [int]$at) }
            $eocd = $b.Length - 22
            if ((U32 $eocd) -ne 101010256 -or $b[$eocd + 20] -ne 0 -or $b[$eocd + 21] -ne 0) { return $false }
            $cd = U32 ($eocd + 16)
            if ([Text.Encoding]::ASCII.GetString($b, [int]($cd - 16), 16) -cne 'APK Sig Block 42') { return $false }
            $size = U64 ($cd - 24)
            $block = $cd - $size - 8
            if ($block -lt 0 -or (U64 $block) -ne $size) { return $false }
            $pos = $block + 8
            $end = $cd - 24
            $v2 = 0
            $sha = [Security.Cryptography.SHA256]::Create()
            while ($pos -lt $end) {
                $len = U64 $pos
                if ($len -lt 4 -or $len -gt $end - $pos) { return $false }
                # signature schemes v2, v3 and v3.1
                if (@(1896449818, 4031998144, 462663009) -contains (U32 ($pos + 8))) {
                    $at = $pos + 16
                    $stop = $at + (U32 ($pos + 12))
                    if ($stop -gt $pos + 8 + $len) { return $false }
                    while ($at -lt $stop) {
                        $cert = $at + 12 + (U32 ($at + 8)) + 4 # past the digests and the certificate list's length
                        $hash = $sha.ComputeHash($b, [int]($cert + 4), [int](U32 $cert))
                        if ((($hash | ForEach-Object { $_.ToString('x2') }) -join '') -ne $Signer) { return $false }
                        if ((U32 ($pos + 8)) -eq 1896449818) { $v2++ }
                        $at += 4 + (U32 $at)
                    }
                }
                $pos += 8 + $len
            }
            return $v2 -gt 0
        } catch { return $false }
    }

    # ---------- Install ----------
    Step 'Install'
    $apk = $env:TVD_APK
    if (-not $apk) {
        Say '  Downloading the latest release...'
        $apk = Join-Path $backup 'lintel-portal.apk'
        $sums = Join-Path $backup 'SHA256SUMS.txt'
        Invoke-WebRequest -UseBasicParsing "$Release/lintel-portal.apk" -OutFile $apk
        Invoke-WebRequest -UseBasicParsing "$Release/SHA256SUMS.txt" -OutFile $sums
        $hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()
        if (-not (Select-String -Path $sums -Pattern "^$hash .*lintel-portal.apk" -Quiet)) { throw "The download doesn't match its published checksum; nothing was installed." }
        if (-not (Test-Signer $apk)) { throw "The download isn't signed with this project's key; nothing was installed." }
        Ok 'Checksum and signature are right.'
    }
    $result = (Adb -s $script:Serial install -r $apk) -join "`n"
    if ($result -match 'INSTALL_FAILED_VERSION_DOWNGRADE') { throw "$result`nA newer version is already installed. To go back, uninstall it first (this removes its settings and sign-ins): adb uninstall $Pkg" }
    if ($result -match 'UPDATE_INCOMPATIBLE') { throw "$result`nThe installed copy was signed with a different key. Uninstall it first (this removes its settings and sign-ins): adb uninstall $Pkg" }
    if ($result -notmatch 'Success') { throw "Install failed: $result" }
    Portal cmd package compile -m speed -f $Pkg | Out-Null
    Ok 'Installed.'
    $config = $env:TVD_CONFIG
    if ($config) {
        $dest = "/sdcard/Android/data/$Pkg/files"
        Portal mkdir -p $dest | Out-Null
        Adb -s $script:Serial push $config "$dest/config.json" | Out-Null
        Portal am force-stop $Pkg | Out-Null # the app moves the file into private storage when it starts
        Start-Sleep -Seconds 1
        Portal am start -n "$Pkg/.MainActivity" | Out-Null
        Start-Sleep -Seconds 4
        if ((Portal ls $dest) -match 'config.json') { Warn 'Settings NOT imported: check config.json for mistakes. The Portal keeps its old ones.' } else { Ok 'Settings imported.' }
    } else {
        Say '  No settings file given: when Lintel opens, choose Settings from phone (in All apps) and a short guide asks for the rest.'
    }

    # ---------- Home screen and access ----------
    Step 'Home screen and access'
    Portal cmd package set-home-activity "$Pkg/.MainActivity" | Out-Null
    $home = ((Portal cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME) | Select-Object -Last 1)
    if ($home -like "$Pkg/*") { Ok 'Lintel is the home screen.' } else { Warn "Couldn't set it. Press the Portal's Home button and, if asked, choose Lintel and Always." }
    Say "`n  Notification access`n  For Continue watching, Now playing and the screensaver's music controls: it shows what's`n  playing. Lintel doesn't read your notifications."
    if ((Portal settings get secure enabled_notification_listeners) -match [regex]::Escape($Listener)) { Ok 'Already allowed.' }
    elseif (Yes-No 'Allow it?') {
        Portal cmd notification allow_listener $Listener | Out-Null
        Start-Sleep -Seconds 2
        if ((Portal settings get secure enabled_notification_listeners) -match [regex]::Escape($Listener)) { Ok 'Allowed.' } else { Warn 'That didn''t work. Run this again, or do without those features.' }
    }

    # ---------- Facebook apps ----------
    Step 'Facebook apps'
    $found = @($Debloat.Keys | Where-Object { (Portal pm list packages $_) -contains "package:$_" })
    if ($found.Count -eq 0) { Say '  None of the usual Facebook apps are installed.' }
    else {
        Say "  The Portal ships with Facebook apps that use memory and processor time all the time.`n  These are on this Portal (nothing is deleted; restore.txt in the backup brings them back):`n"
        foreach ($p in $found) { Say "    - $($Debloat[$p])" }
        Say "`n  1. Remove all of the above`n  2. Choose one by one`n  3. Keep them all"
        $choice = Ask 'Which?' '3'
        if ($choice -ne '3') {
            $removed = 0
            foreach ($p in $found) {
                if ($choice -eq '2' -and -not (Yes-No "  Remove $($Debloat[$p])?" 'n')) { continue }
                if (((Portal pm uninstall -k --user 0 $p) -join '') -match 'Success') {
                    Add-Content -Path $restore -Value "adb shell cmd package install-existing --user 0 $p"
                    $removed++
                } else { Warn "Couldn't remove $($Debloat[$p])." }
            }
            Ok "Removed $removed. To bring one back: the lines in $restore"
        }
    }

    # ---------- Wi-Fi debugging ----------
    Step 'Wi-Fi debugging (optional)'
    if ($script:Serial -match ':') { Say '  Already over Wi-Fi.' }
    else {
        Say "  Wi-Fi debugging lets this computer update the Portal later without a cable. Every restart of`n  the Portal switches it off again, and while it is on anyone on your network could try to`n  connect (the Portal asks you to allow each new computer). Skip it if you would rather not."
        if (Yes-No 'Turn on Wi-Fi debugging?' 'n') {
            $ip = ((Portal ip -f inet addr show wlan0) -join ' ') -replace '.*inet (\d+\.\d+\.\d+\.\d+).*', '$1'
            Adb -s $script:Serial tcpip 5555 | Out-Null
            Start-Sleep -Seconds 2
            if ($ip -match '^\d+\.\d+\.\d+\.\d+$') { Ok "On, until the Portal restarts: ${ip}:5555. Reserve that address for the Portal in your router." }
            else { Warn 'Switched on, but I couldn''t read the Portal''s address: it is in the Portal''s Wi-Fi settings.' }
        }
    }

    Portal am start -n "$Pkg/.MainActivity" | Out-Null
    Write-Host "`n$Rule" -ForegroundColor DarkGray
    Write-Host '  [OK] Done. You shouldn''t need this computer again.' -ForegroundColor Green
    Say "`n  - Settings    All apps > Settings from phone (the first time, it guides you)`n  - Favourites  press and hold an app, then use the arrows`n  - Screensaver tap the clock to start it`n`n  Now turn USB debugging off on the Portal if you won't use it again (Developer options).`n  (Leave it on if you set up Wi-Fi debugging.)"
}
