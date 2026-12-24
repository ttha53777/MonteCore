# Packages what Gradle has already built, so the image has exactly the code that was tested.
# Run ./gradlew installDist first.
FROM eclipse-temurin:21-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7 AS runtime
USER 65534

FROM runtime AS worker
COPY worker/build/install/worker /opt/worker
ENTRYPOINT ["/opt/worker/bin/worker"]

FROM runtime AS check
COPY cluster/build/install/cluster /opt/cluster
ENTRYPOINT ["/opt/cluster/bin/cluster"]
