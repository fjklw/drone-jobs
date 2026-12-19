# 앱 서명키(.jks)를 한 번 만들고, GitHub Secrets 에 넣을 값을 보여 줍니다.
#   powershell -ExecutionPolicy Bypass -File android\tools\make-keystore.ps1
#
# ※ 만든 .jks 파일과 비밀번호는 반드시 따로 백업하세요 (USB·개인 클라우드 등).
#   잃어버리면 이미 설치된 앱을 업데이트할 수 없고, 새 앱으로 다시 설치해야 합니다.
#   저장소(git)에는 절대 넣지 마세요 (.gitignore 에 *.jks 가 들어 있음).

$ErrorActionPreference = "Stop"

# keytool 찾기: Android Studio 내장 JDK → JAVA_HOME → PATH
$candidates = @(
    "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe",
    "$env:LOCALAPPDATA\Programs\Android Studio\jbr\bin\keytool.exe"
)
if ($env:JAVA_HOME) { $candidates += "$env:JAVA_HOME\bin\keytool.exe" }
$keytool = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $keytool) {
    $cmd = Get-Command keytool -ErrorAction SilentlyContinue
    if ($cmd) { $keytool = $cmd.Source }
}
if (-not $keytool) { throw "keytool 을 찾지 못했습니다. Android Studio 를 설치한 뒤 다시 실행하세요." }

$defaultDir = Join-Path $env:USERPROFILE "Documents\앱서명키"
$dir = Read-Host "서명키를 저장할 폴더 (Enter = $defaultDir)"
if (-not $dir) { $dir = $defaultDir }
New-Item -ItemType Directory -Force $dir | Out-Null
$jks = Join-Path $dir "drone-jobs-release.jks"
if (Test-Path $jks) { throw "$jks 가 이미 있습니다. 기존 키를 그대로 쓰세요 (덮어쓰면 업데이트가 안 됩니다)." }

$alias = "jobs"
$sec = Read-Host "서명키 비밀번호 (6자 이상, 기억해 둘 것)" -AsSecureString
$pw = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
if ($pw.Length -lt 6) { throw "비밀번호는 6자 이상이어야 합니다." }

& $keytool -genkeypair -v -keystore $jks -alias $alias -keyalg RSA -keysize 4096 -validity 36500 `
    -storepass $pw -keypass $pw -dname "CN=Drone Jobs, O=Personal, C=KR" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "keytool 실패" }

$b64File = Join-Path $dir "KEYSTORE_BASE64.txt"
[Convert]::ToBase64String([IO.File]::ReadAllBytes($jks)) | Set-Content -Encoding ascii -NoNewline $b64File

Write-Host ""
Write-Host "서명키를 만들었습니다: $jks" -ForegroundColor Green
Write-Host ""
Write-Host "GitHub 저장소 → Settings → Secrets and variables → Actions → New repository secret 에 4개를 넣으세요:"
Write-Host "  KEYSTORE_BASE64   = $b64File 파일 내용 전체 (메모장으로 열어 복사)"
Write-Host "  KEYSTORE_PASSWORD = 방금 입력한 비밀번호"
Write-Host "  KEY_ALIAS         = $alias"
Write-Host "  KEY_PASSWORD      = 방금 입력한 비밀번호"
Write-Host ""
Write-Host "Secrets 에 넣은 뒤에는 $b64File 은 지워도 됩니다. .jks 파일과 비밀번호는 꼭 백업하세요." -ForegroundColor Yellow
