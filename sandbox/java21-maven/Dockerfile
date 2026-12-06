FROM eclipse-temurin:21.0.5_11-jdk-jammy

ARG MAVEN_VERSION=3.9.9
RUN apt-get update && apt-get install -y --no-install-recommends curl git ca-certificates \
    && curl -fsSL https://archive.apache.org/dist/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz \
       | tar -xz -C /opt \
    && ln -s /opt/apache-maven-${MAVEN_VERSION}/bin/mvn /usr/local/bin/mvn \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -g 10001 devforge \
    && useradd -u 10001 -g 10001 -m -s /bin/bash devforge \
    && mkdir -p /home/devforge/.m2/repository /workspace \
    && chown -R 10001:10001 /home/devforge /workspace

USER 10001:10001
WORKDIR /workspace
