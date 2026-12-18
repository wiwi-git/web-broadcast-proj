# oci.sh와 oci-viewers.sh가 같이 쓰는 함수. source로 불러온다.
#
# 가입 API를 쓰지 않는다. 가입하면 실제 인증 메일이 나가고(존재하지 않는 주소라 반송),
# 인증 전에는 방송·댓글을 만들 수 없어서다. 대신 이메일 인증이 끝난 테스트 회원
# (load + 6자 @example.com, 닉네임 부하 + 같은 6자)을 DB에 직접 만들고,
# 끝나면(실패해도) cleanup.sql로 그 회원과 방송·댓글·세션을 지운다.

OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}
BASE_URL=${BASE_URL:-https://live.duse.dev}
PASSWORD=password1

remote() {
  ssh -i "$OCI_KEY" "$OCI_HOST" "$@"
}

psql_remote() {
  remote 'kubectl -n webbroadcast exec -i deploy/postgres -- psql -q -v ON_ERROR_STOP=1 -U webbroadcast -d webbroadcast'
}

# 테스트 회원을 만들고 email, nickname 변수를 채운다
create_load_user() {
  local suffix hash
  suffix=$(openssl rand -hex 3)
  email="load${suffix}@example.com"
  nickname="부하${suffix}"
  # Spring BCryptPasswordEncoder와 같은 $2a$10$ 형식 (htpasswd는 $2y$로 내지만 알고리즘이 같다)
  hash=$(htpasswd -bnBC 10 "" "$PASSWORD" | tr -d ':\n' | sed 's/^\$2y/$2a/')

  echo "▶ 테스트 회원 만들기: $email"
  psql_remote <<SQL
insert into app_user (id, email, password_hash, nickname, channel_name, created_at, role,
                      terms_agreed_at, terms_version, email_verified_at)
values (gen_random_uuid(), '$email', '$hash', '$nickname', '$nickname', now(), 'USER',
        now(), 'load-test', now());
SQL
}

delete_load_users() {
  echo "▶ 테스트 회원 지우기"
  psql_remote < cleanup.sql
}
