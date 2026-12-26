# 仅用于 Testcontainers/CI 的 MinIO 镜像构建；构建上下文需含已校验的 minio 二进制。
FROM alpine:3.20
COPY minio /usr/bin/minio
RUN chmod 0755 /usr/bin/minio && mkdir -p /data
EXPOSE 9000
ENTRYPOINT ["/usr/bin/minio"]

