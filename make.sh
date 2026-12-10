#!/usr/bin/env bash
set -eu

project="${1:-Project}"
./build.sh "$project"
mkdir -p "dist/$project/Server"

jar cfe "dist/$project-Server.jar" "$project.Server.Server" \
    "$project"/Server/*.class "$project"/Common/*.class "$project"/Exceptions/*.class
jar cfe "dist/$project-Client.jar" "$project.Client.ClientUI" \
    $(find "$project/Client" "$project/Common" -type f -name '*.class')

cp "$project/Server/cards.txt" "dist/$project/Server/cards.txt"
jar --create --no-manifest --file "dist/$project-Server.zip" \
    -C dist "$project-Server.jar" \
    -C dist "$project/Server/cards.txt"

printf 'Created %s-Client.jar, %s-Server.jar and %s-Server.zip in dist/\n' \
    "$project" "$project" "$project"
