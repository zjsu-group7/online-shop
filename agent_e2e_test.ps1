# Agent+ iteration6 full-chain self-test (all labels in English to avoid PS5 encoding issues)
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$base = if ($env:AGENT_BASE_URL) { $env:AGENT_BASE_URL.TrimEnd('/') } else { "http://localhost:8080" }
$key = if ($env:AGENT_API_KEY) { $env:AGENT_API_KEY } else { "sk-04cb2bd97d9144a0a40b941aa625a2fb" }
$pass = 0; $fail = 0
function Check($name, $cond, $detail) {
  if ($cond) { Write-Output "PASS  $name  $detail"; $script:pass++ }
  else { Write-Output "FAIL  $name  $detail"; $script:fail++ }
}
function Trunc($s, $n) { if ($s) { $s.Substring(0, [Math]::Min($n, $s.Length)) } else { "" } }
function Call($method, $url, $body, $useIdempotency) {
  $h = @{ Authorization = "Bearer $key"; "API-Version" = "2026-11-19"; "Content-Type" = "application/json" }
  if ($useIdempotency) { $h["Idempotency-Key"] = [guid]::NewGuid().ToString() }
  try {
    if ($body) { $r = Invoke-WebRequest -Method $method -Uri $url -Headers $h -Body $body -UseBasicParsing -TimeoutSec 20 }
    else { $r = Invoke-WebRequest -Method $method -Uri $url -Headers $h -UseBasicParsing -TimeoutSec 20 }
    return @{ ok = $true; status = $r.StatusCode; body = $r.Content; headers = $r.Headers }
  } catch {
    $resp = $_.Exception.Response
    $st = if ($resp) { [int]$resp.StatusCode } else { 0 }
    $b = ""
    if ($resp) { try { $reader = New-Object System.IO.StreamReader($resp.GetResponseStream()); $b = $reader.ReadToEnd() } catch {} }
    return @{ ok = $false; status = $st; body = $b; headers = $null }
  }
}
function CallNoAuth($method, $url, $body) {
  $h = @{ "API-Version" = "2026-11-19"; "Content-Type" = "application/json" }
  try {
    if ($body) { $r = Invoke-WebRequest -Method $method -Uri $url -Headers $h -Body $body -UseBasicParsing -TimeoutSec 15 }
    else { $r = Invoke-WebRequest -Method $method -Uri $url -Headers $h -UseBasicParsing -TimeoutSec 15 }
    return @{ ok = $true; status = $r.StatusCode; body = $r.Content }
  } catch {
    $resp = $_.Exception.Response; $st = if ($resp) { [int]$resp.StatusCode } else { 0 }; $b = ""
    if ($resp) { try { $reader = New-Object System.IO.StreamReader($resp.GetResponseStream()); $b = $reader.ReadToEnd() } catch {} }
    return @{ ok = $false; status = $st; body = $b }
  }
}

Write-Output "========== Agent+ E2E SELF-TEST =========="

# 1. feed
$f = Call "GET" "$base/api/agent/feed?page=1&size=50" $null $false
$fj = $f.body | ConvertFrom-Json
Check "1.feed returns 200" ($f.status -eq 200) "status=$($f.status)"
Check "1.feed has products" ($fj.products.Count -ge 1) "count=$($fj.products.Count) total=$($fj.total)"
$prodId = $fj.products[0].id
$pname = $fj.products[0].name
Write-Output "      using product id=$prodId name=$pname price=$($fj.products[0].price) stock=$($fj.products[0].stock)"

# 2. auth enforcement: no Authorization -> 401
$na = CallNoAuth "GET" "$base/api/agent/feed?page=1&size=1" $null
Check "2.no-auth returns 401" ($na.status -eq 401) "status=$($na.status) body=$($na.body)"

# 3. API-Version enforcement: missing header -> 400 (use a header set without it)
try {
  $h2 = @{ Authorization = "Bearer $key"; "Content-Type" = "application/json" }
  $r2 = Invoke-WebRequest -Uri "$base/api/agent/feed?page=1&size=1" -Method GET -Headers $h2 -UseBasicParsing -TimeoutSec 10
  Check "3.no-apiversion returns 400" ($false) "got status=$($r2.StatusCode) expected 400"
} catch {
  $resp = $_.Exception.Response; $st = if ($resp) { [int]$resp.StatusCode } else { 0 }
  Check "3.no-apiversion returns 400" ($st -eq 400) "status=$st"
}

# 4. create cart
$cartBody = @{ line_items = @(@{ id = $prodId; quantity = 1 }); buyer = @{ email = "e2e@test.com" } } | ConvertTo-Json -Depth 5 -Compress
$c = Call "POST" "$base/carts" $cartBody $true
$cj = $c.body | ConvertFrom-Json
Check "4.create cart returns 201" ($c.status -eq 201) "status=$($c.status)"
$cartId = $cj.id
Check "4.cart has id + line_items" ($cartId -and $cj.line_items.Count -ge 1) "cartId=$cartId"
Check "4.cart totals present" ($cj.totals.Count -ge 1) ""

# 5. get cart
$cg = Call "GET" "$base/carts/$cartId" $null $false
Check "5.get cart returns 200" ($cg.status -eq 200) "status=$($cg.status)"

# 6. update cart (quantity 2)
$updBody = @{ line_items = @(@{ id = $prodId; quantity = 2 }) } | ConvertTo-Json -Depth 5 -Compress
$cu = Call "PUT" "$base/carts/$cartId" $updBody $true
$cuj = $cu.body | ConvertFrom-Json
Check "6.update cart returns 200" ($cu.status -eq 200) "status=$($cu.status)"
Check "6.cart quantity updated to 2" ($cuj.line_items[0].quantity -eq 2) "qty=$($cuj.line_items[0].quantity)"

# 7. create checkout session
$csBody = @{ buyer = @{ id = "e2e-buyer"; name = "E2E Buyer" }; line_items = @(@{ id = $prodId; quantity = 1 }); currency = "CNY" } | ConvertTo-Json -Depth 5 -Compress
$cs = Call "POST" "$base/checkout_sessions" $csBody $true
$csj = $cs.body | ConvertFrom-Json
Check "7.create checkout returns 201" ($cs.status -eq 201) "status=$($cs.status)"
$csId = $csj.id
Check "7.checkout status in_progress" ($csj.status -eq "in_progress") "status=$($csj.status) id=$csId"

# 8. get checkout session
$csg = Call "GET" "$base/checkout_sessions/$csId" $null $false
Check "8.get checkout returns 200" ($csg.status -eq 200) "status=$($csg.status)"

# 9. complete checkout -> generate order
$compBody = @{ buyer = @{ id = "e2e-buyer"; name = "E2E Buyer" } } | ConvertTo-Json -Depth 5 -Compress
$cp = Call "POST" "$base/checkout_sessions/$csId/complete" $compBody $true
$cpj = $cp.body | ConvertFrom-Json
Check "9.complete returns 200" ($cp.status -eq 200) "status=$($cp.status)"
Check "9.checkout status completed" ($cpj.status -eq "completed") "status=$($cpj.status)"
$orderNo = $cpj.order.id
Check "9.order generated" ($orderNo) "orderNo=$orderNo"
Check "9.order permalink present" ($cpj.order.permalink_url) "url=$($cpj.order.permalink_url)"

# 10. idempotency: repeat complete with SAME idempotency key should not duplicate order
$idkSame = [guid]::NewGuid().ToString()
$hI = @{ Authorization = "Bearer $key"; "API-Version" = "2026-11-19"; "Idempotency-Key" = $idkSame; "Content-Type" = "application/json" }
$csBody2 = @{ buyer = @{ id = "e2e-buyer"; name = "E2E Buyer" }; line_items = @(@{ id = $prodId; quantity = 1 }); currency = "CNY" } | ConvertTo-Json -Depth 5 -Compress
$cs2 = Call "POST" "$base/checkout_sessions" $csBody2 $true
$cs2j = $cs2.body | ConvertFrom-Json
$csId2 = $cs2j.id
# first complete with fixed key
try { $r1 = Invoke-WebRequest -Method POST -Uri "$base/checkout_sessions/$csId2/complete" -Headers $hI -Body $compBody -UseBasicParsing -TimeoutSec 20; $st1 = $r1.StatusCode; $b1 = $r1.Content } catch { $resp = $_.Exception.Response; $st1 = [int]$resp.StatusCode; $reader = New-Object System.IO.StreamReader($resp.GetResponseStream()); $b1 = $reader.ReadToEnd() }
# second complete with SAME key
try { $r2 = Invoke-WebRequest -Method POST -Uri "$base/checkout_sessions/$csId2/complete" -Headers $hI -Body $compBody -UseBasicParsing -TimeoutSec 20; $st2 = $r2.StatusCode; $b2 = $r2.Content; $replayed = $r2.Headers["Idempotent-Replayed"] } catch { $resp = $_.Exception.Response; $st2 = [int]$resp.StatusCode; $reader = New-Object System.IO.StreamReader($resp.GetResponseStream()); $b2 = $reader.ReadToEnd(); $replayed = $null }
Check "10.idempotency first complete ok" ($st1 -eq 200) "status=$st1"
Check "10.idempotency repeat no-duplicate (200 replayed or 409)" ($st2 -eq 200 -or $st2 -eq 409) "status=$st2 replayed=$replayed body=$($b2.Substring(0,[Math]::Min(120,$b2.Length)))"

# 11. cart not found -> 404
$cnf = Call "GET" "$base/carts/cart_nonexistent_xyz" $null $false
Check "11.cart not found 404" ($cnf.status -eq 404) "status=$($cnf.status)"

# 12. checkout session not found -> 404
$snf = Call "GET" "$base/checkout_sessions/cs_nonexistent_xyz" $null $false
Check "11.checkout not found 404" ($snf.status -eq 404) "status=$($snf.status)"

# 13. chat - FAQ hit (custom question)
$chatBody = @{ session_id = "s-e2e-1"; question = "Can I customize this product?"; context = @{ product_id = $prodId } } | ConvertTo-Json -Depth 5 -Compress
$ch = Call "POST" "$base/api/agent/chat" $chatBody $true
$chj = $ch.body | ConvertFrom-Json
Check "12.chat FAQ-hit returns 200" ($ch.status -eq 200) "status=$($ch.status)"
Check "12.chat answer non-empty" ($chj.answer) "answer=$(Trunc $chj.answer 60)"

# 14. chat - non-FAQ -> LLM
$chatBody2 = @{ session_id = "s-e2e-2"; question = "Is this product good as a gift?"; context = @{ product_id = $prodId; history = @(@{ role = "user"; content = "hello" }) } } | ConvertTo-Json -Depth 5 -Compress
$ch2 = Call "POST" "$base/api/agent/chat" $chatBody2 $true
$ch2j = $ch2.body | ConvertFrom-Json
Check "13.chat LLM returns 200" ($ch2.status -eq 200) "status=$($ch2.status)"
Check "13.chat LLM answer non-empty" ($ch2j.answer) "answer=$(Trunc $ch2j.answer 80)"

Write-Output ""
Write-Output "========== SUMMARY: PASS=$pass FAIL=$fail =========="
