#!/usr/bin/env bash
# 메일 발송(Resend SMTP) 설정을 운영 VM의 /opt/web-broadcast/.env에 넣고 K3s Secret(mail)을 만든다. 맥에서 실행한다.
#
#   deploy/k3s/set-mail.sh
#
# - Resend API 키(re_...)는 화면에 보이지 않게 입력받아 ssh 표준 입력으로만 보낸다(명령 인자·셸 기록에 남지 않는다).
# - .env의 기존 MAIL_* 줄은 지우고 새로 쓴다. 바꾸기 전 파일은 .env.bak-<시각>으로 남긴다(권한 600).
# - 그다음 deploy/k3s/secrets.sh를 VM에서 실행해 Secret을 다시 만든다.
# - 서버가 이미 떠 있으면 새 값을 읽도록 다시 시작해야 한다:
#     ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 'kubectl -n webbroadcast rollout restart deployment/server'
set -euo pipefail

OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}
ENV_FILE=/opt/web-broadcast/.env
remote() { ssh -i "$OCI_KEY" "$OCI_HOST" "$@"; }

root="$(cd "$(dirname "$0")/../.." && pwd)"

read -rsp "Resend API 키 (re_로 시작, 입력은 보이지 않습니다): " key
echo
key="${key//[[:space:]]/}"
if [[ ! "$key" =~ ^re_[A-Za-z0-9_]+$ ]]; then
  echo "re_로 시작하는 Resend API 키가 아닙니다. 다시 실행하세요." >&2
  exit 1
fi

# .env는 secrets.sh가 bash로 읽으므로 공백이나 <>가 든 값은 따옴표로 감싼다
remote "set -e
f=$ENV_FILE
cp -p \"\$f\" \"\$f.bak-\$(date +%Y%m%d%H%M%S)\"
grep -v '^MAIL_' \"\$f\" > \"\$f.tmp\" || true
cat >> \"\$f.tmp\"
chmod 600 \"\$f.tmp\"
mv \"\$f.tmp\" \"\$f\"" <<EOF
MAIL_HOST=smtp.resend.com
MAIL_PORT=587
MAIL_USERNAME=resend
MAIL_PASSWORD='$key'
MAIL_SMTP_AUTH=true
MAIL_STARTTLS=true
MAIL_FROM='Duse Live <no-reply@duse.dev>'
EOF
unset key

echo "VM의 .env에 넣었습니다 (비밀번호는 가림):"
remote "grep '^MAIL_' $ENV_FILE | sed 's/^MAIL_PASSWORD=.*/MAIL_PASSWORD=(가림)/'"

echo
echo "K3s Secret을 다시 만듭니다:"
remote 'bash -s' < "$root/deploy/k3s/secrets.sh"
