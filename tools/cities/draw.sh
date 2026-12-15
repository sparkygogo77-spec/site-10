#!/bin/sh
# Compiles the designs (plain Java, no game) and draws them.   sh tools/cities/draw.sh <out folder> <design:yaw:pitch[:width[:cut z]]> ...
set -e
cd "$(dirname "$0")/../.."
J=../_jdk/jdk-25.0.4.1+1/bin
OUT=$1; shift
T=build/cities-tool; mkdir -p $T "$OUT"
P=src/main/java/com/sparky/lanternring/cities
$J/javac -encoding UTF-8 -d $T $(ls $P/Plot.java $P/Builds.java $P/Smithies.java $P/Cathedral.java $P/CityPlan.java 2>/dev/null) tools/cities/Dump.java
$J/java -cp $T Dump $T $(for a in "$@"; do echo ${a%%:*}; done | sort -u)
JAR=$(ls "$HOME"/.gradle/caches/fabric-loom/26.3/minecraft-client*.jar | head -1)
for a in "$@"; do
  IFS=: read -r n y p w c <<X
$a
X
  python tools/cities/draw.py "$JAR" src/main/resources $T/$n.txt "$OUT/$n-${y:-205}${c:+-cut}.png" ${y:-205} ${p:-24} ${w:-1000} $c
done
