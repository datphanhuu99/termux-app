FROM eclipse-temurin:17-jdk-jammy

ARG CMDLINE_TOOLS_VERSION=13114758
ARG GRADLE_VERSION=8.13
ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/cache/gradle
ENV PATH="/opt/gradle/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/build-tools/35.0.0:${PATH}"

RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl unzip zip rsync make file python3 \
    && rm -rf /var/lib/apt/lists/*
RUN mkdir -p "$ANDROID_HOME/cmdline-tools" \
    && curl -fL --retry 3 "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_VERSION}_latest.zip" -o /tmp/tools.zip \
    && unzip -q /tmp/tools.zip -d /tmp/tools \
    && mv /tmp/tools/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest" \
    && rm -rf /tmp/tools /tmp/tools.zip \
    && yes | sdkmanager --licenses >/dev/null \
    && sdkmanager "platform-tools" "platforms;android-36" "build-tools;35.0.0" "ndk;29.0.14206865"
RUN curl -fL --retry 3 "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" -o /tmp/gradle.zip \
    && unzip -q /tmp/gradle.zip -d /opt \
    && mv "/opt/gradle-${GRADLE_VERSION}" /opt/gradle \
    && rm /tmp/gradle.zip

# Robolectric android-all jars for unit tests. Maven Central often returns 429 for these
# large files, so fetch from the Aliyun mirror and verify the Maven Central sha1.
# Robolectric reads ~/.m2 before downloading. Add a line when a test needs a new SDK level.
RUN set -e; m2=/root/.m2/repository/org/robolectric/android-all-instrumented; \
    for spec in 9-robolectric-4913185-2-i4:1d0ba4a4feec8e986d556723a40d352fe52684bb \
                13-robolectric-9030017-i4:b2df2a944e3aba9a8525e0e85edeb04310b58eed; do \
      v=${spec%%:*}; sha=${spec##*:}; mkdir -p "$m2/$v"; f="$m2/$v/android-all-instrumented-$v.jar"; \
      curl -fL --retry 3 "https://maven.aliyun.com/repository/public/org/robolectric/android-all-instrumented/$v/android-all-instrumented-$v.jar" -o "$f"; \
      echo "$sha  $f" | sha1sum -c -; \
    done

COPY docker/build-apk.sh /usr/local/bin/build-apk
WORKDIR /build
ENTRYPOINT ["bash", "/usr/local/bin/build-apk"]
CMD ["debug"]
