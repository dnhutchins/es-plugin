FROM elasticsearch:5.5.1

COPY target/releases/ecpCanRead-1.0-SNAPSHOT.zip /tmp/ecpCanRead-1.0-SNAPSHOT.zip

RUN /usr/share/elasticsearch/bin/elasticsearch-plugin install file:///tmp/ecpCanRead-1.0-SNAPSHOT.zip
