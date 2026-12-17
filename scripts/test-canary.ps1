# =====================================================================
# Canary 트래픽 분배 테스트 스크립트 (개선판)
#  - Ingress 주소로 N회 요청을 보내 v1/v2 응답 비율을 집계
#
#  [기존 스크립트의 문제]
#  - $resp -match "v2" 는 응답 "어디든" v2라는 글자만 있으면 v2로 셈
#    → v1 응답에 v2 문자열이 섞여 있으면 v1이 v2로 잘못 집계됨
#  - HTTP 상태 코드를 보지 않아 404/500 오류 응답도 정상처럼 처리됨
#  - 응답 원문을 보여 주지 않아 무엇이 왜 그렇게 분류됐는지 알 수 없었음
#
#  [개선 내용]
#  1) 상태 코드가 200이 아니면 Error로 분류 (코드별로 집계)
#  2) JSON이면 version 필드 값으로 정확히 판정
#  3) JSON이 아니면 v1/v2를 "단어 단위"로만 매칭 (부분 문자열 오판 방지)
#  4) 서로 다른 응답 원문을 샘플로 출력해 눈으로 확인 가능
# =====================================================================
param(
    [int]$Count = 100,
    [string]$Url = "http://localhost/api/version"
)

# 집계용 해시테이블: 키 = 판정 결과(v1, v2, HTTP 404 등), 값 = 횟수
$tally   = @{}
# 서로 다른 응답 원문 샘플 (원문 → 판정 결과), 최대 5종만 보관
$samples = [ordered]@{}

Write-Host "[$Url] 로 총 $Count 회 요청을 전송합니다..." -ForegroundColor Cyan

for ($i = 1; $i -le $Count; $i++) {
    # -w 옵션으로 본문 뒤에 줄바꿈 + HTTP 상태 코드를 덧붙여 받음
    #  → 출력의 마지막 줄 = 상태 코드, 나머지 = 본문
    $out = curl.exe -s --max-time 3 -w "`n%{http_code}" $Url
    $lines = @($out)                       # 한 줄짜리 응답도 배열로 통일
    $code  = $lines[-1].Trim()
    $body  = ($lines[0..([math]::Max(0, $lines.Count - 2))] -join "`n").Trim()
    if ($lines.Count -eq 1) { $body = "" } # 본문 없이 코드만 온 경우

    # ---- 판정 ----
    if ($code -eq "000") {
        $result = "Error (연결 실패/타임아웃)"     # curl이 서버에 닿지 못함
    }
    elseif ($code -ne "200") {
        $result = "Error (HTTP $code)"              # 404, 503 등은 버전 판정 대상이 아님
    }
    else {
        $result = $null
        # (1) JSON이면 버전 필드를 직접 읽음 (필드 이름은 흔한 후보를 순서대로 시도)
        try {
            $json = $body | ConvertFrom-Json -ErrorAction Stop
            foreach ($key in @("version", "appVersion", "APP_VERSION")) {
                if ($json.PSObject.Properties.Name -contains $key) {
                    $result = [string]$json.$key
                    break
                }
            }
        } catch { }   # JSON이 아니면 아래 (2)로 넘어감

        # (2) JSON 필드로 못 찾았으면 v1/v2를 "단어 단위"로만 찾음
        #     \b 는 단어 경계: "api/v2x"나 "my-app-v2-..." 같은 부분 일치를 줄여 줌
        if (-not $result) {
            $m = [regex]::Matches($body, '\bv[12]\b')
            $found = @($m | ForEach-Object { $_.Value } | Select-Object -Unique)
            if ($found.Count -eq 1)     { $result = $found[0] }
            elseif ($found.Count -gt 1) { $result = "판정 불가 (v1과 v2가 모두 포함됨)" }
            else                        { $result = "판정 불가 (버전 정보 없음)" }
        }
    }

    # 집계
    if ($tally.ContainsKey($result)) { $tally[$result]++ } else { $tally[$result] = 1 }

    # 처음 보는 응답이면 샘플로 저장 (원문이 너무 길면 200자까지만)
    $key = if ($body.Length -gt 200) { $body.Substring(0, 200) + "..." } else { $body }
    $key = "[$code] $key"
    if (-not $samples.Contains($key) -and $samples.Count -lt 5) { $samples[$key] = $result }
}

# ---- 결과 출력 ----
Write-Host "----------------------------------------"
# v1, v2를 먼저, 나머지(오류/판정 불가)는 그 아래에 출력
$order = @("v1", "v2") + @($tally.Keys | Where-Object { $_ -notin @("v1", "v2") } | Sort-Object)
foreach ($k in $order) {
    $n   = if ($tally.ContainsKey($k)) { $tally[$k] } else { 0 }
    $pct = [math]::Round(($n / $Count) * 100, 1)
    $label = switch ($k) { "v1" { "v1 (Stable)" } "v2" { "v2 (Canary)" } default { $k } }
    $color = switch ($k) { "v1" { "Green" } "v2" { "Yellow" } default { "Red" } }
    Write-Host ("{0,-12}: {1,3} 회 ({2}%)" -f $label, $n, $pct) -ForegroundColor $color
}
Write-Host "----------------------------------------"

# 판정 근거를 눈으로 확인할 수 있도록 응답 원문 샘플 출력
Write-Host "응답 원문 샘플 (서로 다른 응답 최대 5종):" -ForegroundColor Cyan
foreach ($s in $samples.Keys) {
    Write-Host ("  => {0}" -f $samples[$s]) -ForegroundColor DarkCyan
    Write-Host ("     {0}" -f $s)
}