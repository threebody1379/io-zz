# 使用podman 安装环境

## redis 
```shell
podman pull redis:8.8.0

podman run -d --name redis_server -p 6379:6379 redis:8.8.0 --requirepass zz@2026
```

## mysql
```shell
podman pull mysql:8.4.10

podman run -d --name mysql-8.4.10 -p 3306:3306 -e MYSQL_ROOT_PASSWORD="zz@2026" mysql:8.4.10 
```

## nacos
```shell
podman pull nacos/nacos-server:v3.2.3


NACOS_AUTH_TOKEN = "UUtvVHloUnh3U3N2T05icXhtYkxWQXRlamFERmdwaHA="  # QKoTyhRxwSsvONbqxmbLVAtejaDFgphp经过base64编码
NACOS_AUTH_IDENTITY_KEY = "root"
NACOS_AUTH_IDENTITY_VALUE = "zz@2026"

podman run --name nacos-standalone-derby \
    -e MODE=standalone \
    -e NACOS_AUTH_TOKEN=UUtvVHloUnh3U3N2T05icXhtYkxWQXRlamFERmdwaHA= \
    -e NACOS_AUTH_IDENTITY_KEY=root \
    -e NACOS_AUTH_IDENTITY_VALUE=zz@2026 \
    -p 8080:8080 \
    -p 8848:8848 \
    -p 9848:9848 \
    -d nacos/nacos-server:v3.2.3
```

## rocketmq
```shell
podman pull apache/rocketmq:5.5.0

podman network create rocketmq

podman run -d --name rmqnamesrv -p 9876:9876 --network rocketmq apache/rocketmq:5.5.0 sh mqnamesrv

podman run -d \
--name rmqbroker \
--network rocketmq \
-p 10912:10912 -p 10911:10911 -p 10909:10909 \
-p 9080:8080 -p 9081:8081 \
-e "NAMESRV_ADDR=rmqnamesrv:9876" \
-e "JAVA_OPT=-Xms512m -Xmx512m" \
apache/rocketmq:5.5.0 sh mqbroker --enable-proxy

```

## Qdrant
```shell
podman run -d \
  --name qdrant \
  --restart always \
  -p 6333:6333 \
  -p 6334:6334 \
  -p 6335:6335 \
  -e QDRANT__SERVICE__API_KEY=zz@2026 \
  qdrant/qdrant:latest


```