#!/usr/bin/env bash
# 主流程：登录 -> 建库 -> 上传 Markdown -> 等待入库 -> 流式问答 -> 删除后再问
set -euo pipefail
BASE="${BASE_URL:-http://127.0.0.1:8088}"
WORKDIR="${WORKDIR:-/tmp/zhiqi-e2e}"
mkdir -p "$WORKDIR"

echo "== 健康检查 =="
curl -fsS "$BASE/api/health" | tee "$WORKDIR/health.json"
echo

login_with_captcha() {
  local tenant="$1"
  local username="$2"
  local password="$3"
  python3 - "$BASE" "$tenant" "$username" "$password" <<'PY'
import base64, json, re, sys, urllib.request

base, tenant, username, password = sys.argv[1:5]
with urllib.request.urlopen(base + "/api/auth/captcha") as resp:
    captcha = json.load(resp)
svg = base64.b64decode(captcha["image"].split(",", 1)[1]).decode("utf-8")
code = "".join(re.findall(r">([A-Z0-9])</text>", svg))
if len(code) != 4:
    raise SystemExit("无法从验证码图片读取字符")
payload = json.dumps({
    "tenantCode": tenant,
    "username": username,
    "password": password,
    "captchaId": captcha["captchaId"],
    "captchaCode": code,
}).encode("utf-8")
req = urllib.request.Request(
    base + "/api/auth/login",
    data=payload,
    headers={"Content-Type": "application/json"},
    method="POST",
)
with urllib.request.urlopen(req) as resp:
    print(json.load(resp)["token"])
PY
}

echo "== 甲公司登录 =="
TOKEN_A=$(login_with_captcha "tenant-a" "admin" "${E2E_PASSWORD:-Admin@123}")

echo "== 新建知识库 =="
KB_A=$(curl -fsS -X POST "$BASE/api/kbs" \
  -H "Authorization: Bearer $TOKEN_A" \
  -H 'Content-Type: application/json' \
  -d '{"name":"人事制度","description":"演示库"}' | python3 -c 'import sys,json; print(json.load(sys.stdin)["id"])')
echo "kb=$KB_A"

cat > "$WORKDIR/leave.md" <<'EOF'
# 休假制度

## 年假

员工每年享有五天带薪年假。申请年假需提前三个工作日提交。

## 病假

病假需提供医院证明。连续病假超过三天的，由部门负责人审批。
EOF

echo "== 上传 Markdown =="
UPLOAD=$(curl -fsS -X POST "$BASE/api/kbs/$KB_A/documents" \
  -H "Authorization: Bearer $TOKEN_A" \
  -F "file=@$WORKDIR/leave.md")
echo "$UPLOAD" | tee "$WORKDIR/upload.json"
DOC_A=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])' <<<"$UPLOAD")

echo "== 等待入库 =="
for i in $(seq 1 40); do
  STATUS=$(curl -fsS "$BASE/api/kbs/$KB_A/documents" -H "Authorization: Bearer $TOKEN_A" \
    | python3 -c 'import json,sys; docs=json.load(sys.stdin); print(docs[0]["status"] if docs else "EMPTY")')
  echo "poll $i status=$STATUS"
  if [[ "$STATUS" == "READY" ]]; then
    break
  fi
  if [[ "$STATUS" == "FAILED" ]]; then
    curl -fsS "$BASE/api/kbs/$KB_A/documents" -H "Authorization: Bearer $TOKEN_A"
    exit 1
  fi
  sleep 2
done
if [[ "$STATUS" != "READY" ]]; then
  echo "入库超时"
  exit 1
fi

echo "== 流式问答 =="
curl -fsS -N -X POST "$BASE/api/chat/stream" \
  -H "Authorization: Bearer $TOKEN_A" \
  -H 'Content-Type: application/json' \
  -d "{\"kbId\":\"$KB_A\",\"query\":\"年假有几天？\"}" | tee "$WORKDIR/chat.sse"
echo
python3 - <<'PY'
from pathlib import Path
text = Path("/tmp/zhiqi-e2e/chat.sse").read_text(encoding="utf-8")
answers = []
for line in text.splitlines():
    if not line.startswith("data:"):
        continue
    raw = line[5:].strip()
    if not raw.startswith("{"):
        continue
    import json
    payload = json.loads(raw)
    if payload.get("answer"):
        answers.append(payload["answer"])
if not answers or "五天" not in answers[-1]:
    raise SystemExit("最终回答没有写出年假天数")
if "citations" not in text and "[1]" not in text:
    raise SystemExit("回答中没有看到引用")
print("问答检查通过")
PY

echo "== 乙公司不能读甲公司知识库 =="
TOKEN_B=$(login_with_captcha "tenant-b" "admin" "${E2E_PASSWORD:-Admin@123}")
CODE=$(curl -s -o "$WORKDIR/cross.json" -w "%{http_code}" "$BASE/api/kbs/$KB_A/documents" -H "Authorization: Bearer $TOKEN_B")
echo "cross status=$CODE"
if [[ "$CODE" != "403" && "$CODE" != "404" ]]; then
  echo "跨租户访问未被拒绝"
  cat "$WORKDIR/cross.json"
  exit 1
fi

echo "== 删除文档 =="
curl -fsS -X DELETE "$BASE/api/kbs/$KB_A/documents/$DOC_A" -H "Authorization: Bearer $TOKEN_A"
echo
sleep 2
LEFT=$(curl -fsS "$BASE/api/kbs/$KB_A/documents" -H "Authorization: Bearer $TOKEN_A")
echo "$LEFT"
python3 - <<PY
import json
docs = json.loads('''$LEFT''')
if docs:
    raise SystemExit("删除后文档列表仍不为空")
print("删除后列表为空")
PY

echo "== 删除后再问 =="
curl -fsS -N -X POST "$BASE/api/chat/stream" \
  -H "Authorization: Bearer $TOKEN_A" \
  -H 'Content-Type: application/json' \
  -d "{\"kbId\":\"$KB_A\",\"query\":\"年假有几天？\"}" | tee "$WORKDIR/chat-after-delete.sse"
echo
python3 - <<'PY'
from pathlib import Path
text = Path("/tmp/zhiqi-e2e/chat-after-delete.sse").read_text(encoding="utf-8")
if "五天带薪年假" in text:
    raise SystemExit("删除后仍检索到已删文档内容")
print("删除后不再引用原文")
PY

echo "主流程全部通过"
