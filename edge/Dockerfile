# 보조 서버(Render·Koyeb 무료): 시청 화면이 3초마다 부르는 공개 GET 세 개만 2초씩 캐시해 나눠 준다.
# 영상·쓰기·로그인은 받지 않는다. 설정은 .scratch/scaling/render-koyeb.md, 배포는 edge/README.md
FROM nginx:1.29-alpine

# nginx 공식 이미지는 시작할 때 /etc/nginx/templates/*.template의 ${변수}를 환경변수로 채운다
COPY default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx.conf /etc/nginx/nginx.conf

# Render는 PORT를 넣어 주고(기본 10000), Koyeb은 서비스 설정의 포트를 쓴다. 넣지 않으면 8080
ENV PORT=8080 \
    ORIGIN_URL=https://live.duse.dev \
    ORIGIN_HOST=live.duse.dev \
    ALLOWED_ORIGIN=https://live.duse.dev \
    EDGE_NAME=edge \
    NGINX_ENVSUBST_FILTER=^(PORT|ORIGIN_URL|ORIGIN_HOST|ALLOWED_ORIGIN|EDGE_NAME)$

EXPOSE 8080
