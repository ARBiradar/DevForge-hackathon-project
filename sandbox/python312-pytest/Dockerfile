FROM python:3.12.7-slim-bookworm

RUN pip install --no-cache-dir pytest==8.3.4 coverage==7.6.9 \
    && groupadd -g 10001 devforge \
    && useradd -u 10001 -g 10001 -m -s /bin/bash devforge \
    && mkdir -p /workspace && chown -R 10001:10001 /workspace

USER 10001:10001
WORKDIR /workspace
