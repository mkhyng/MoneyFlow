#!/usr/bin/env python3
"""Fail closed before distributing an update. Requires the previous installed APK."""
import argparse
import os
from pathlib import Path
import re
import subprocess


def output(*args):
    return subprocess.check_output([str(arg) for arg in args], text=True, stderr=subprocess.STDOUT)


def metadata(aapt, apk):
    text = output(aapt, 'dump', 'badging', apk)
    match = re.search(r"package: name='([^']+)' versionCode='(\d+)'", text)
    if not match:
        raise ValueError('Cannot read APK package/version')
    return match[1], int(match[2])


def certificates(apksigner, apk):
    text = output(apksigner, 'verify', '--print-certs', apk)
    digests = set(re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)', text))
    if not digests:
        raise ValueError('APK has no verified signer')
    return {digest.lower() for digest in digests}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('previous', type=Path)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('--build-tools', type=Path, required=True)
    args = parser.parse_args()
    previous = metadata(args.build_tools / 'aapt', args.previous)
    candidate = metadata(args.build_tools / 'aapt', args.candidate)
    if previous[0] != candidate[0]:
        raise SystemExit('BLOCKED: different applicationId')
    if candidate[1] <= previous[1]:
        raise SystemExit('BLOCKED: versionCode must increase')
    if certificates(args.build_tools / 'apksigner', args.previous) != certificates(args.build_tools / 'apksigner', args.candidate):
        raise SystemExit('BLOCKED: signatures differ; do not uninstall the installed app')
    expected = os.environ.get('MONEYFLOW_CERT_SHA256')
    if expected and certificates(args.build_tools / 'apksigner', args.candidate) != {expected.lower()}:
        raise SystemExit('BLOCKED: signer differs from pinned certificate')
    print('PASS: package, increasing versionCode, matching verified certificates')
    print('Database preservation must also pass tests; this does not simulate installation on a phone.')


if __name__ == '__main__':
    main()
