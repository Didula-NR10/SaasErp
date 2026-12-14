#!/bin/sh
set -eu
test -d /tmp/hich-stage02fg-tls
chown -R redis:redis /tmp/hich-stage02fg-tls
chmod 700 /tmp/hich-stage02fg-tls
chmod 600 /tmp/hich-stage02fg-tls/*
