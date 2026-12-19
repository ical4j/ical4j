#!/usr/bin/env python3
"""Write the notes for an ical4j release to stdout.

The notes are GitHub's generated release notes (grouped by the categories in .github/release.yml),
preceded by a Highlights section collected from the "Release notes" section of each pull request's
description (see .github/pull_request_template.md).

Usage: release-notes.py --repo ical4j/ical4j --tag ical4j-4.5.1 [--previous-tag ical4j-4.5.0]

Requires the gh CLI, authenticated (GH_TOKEN in CI).
"""
import argparse
import json
import re
import subprocess
import sys

SECTION = re.compile(r'^##\s+Release notes\s*$(.*?)(?=^##\s|\Z)', re.MULTILINE | re.DOTALL | re.IGNORECASE)
COMMENT = re.compile(r'<!--.*?-->', re.DOTALL)
# "None", "None.", "N/A", "None. Test-only change." -- the template asks for "None" for internal changes
NOTHING = re.compile(r'^\W*(none|n/?a)\b', re.IGNORECASE)
# attribution footers that tools append to the end of a description, and so to its last section
FOOTER = re.compile(r'^\s*(🤖 Generated with|Co-Authored-By:).*$', re.MULTILINE | re.IGNORECASE)


def gh_api(path, *fields):
    args = ['gh', 'api', path]
    for field in fields:
        args += ['-f', field]
    if fields:
        args[2:2] = ['-X', 'POST']
    return json.loads(subprocess.run(args, check=True, capture_output=True, text=True).stdout)


def release_notes(body):
    """The text of the "Release notes" section of a PR description, or None if it says nothing."""
    match = SECTION.search(body or '')
    if not match:
        return None
    text = FOOTER.sub('', COMMENT.sub('', match.group(1))).strip()
    if not text or NOTHING.match(text):
        return None
    return text


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--repo', required=True)
    parser.add_argument('--tag', required=True)
    parser.add_argument('--previous-tag', default='')
    args = parser.parse_args()

    fields = [f'tag_name={args.tag}']
    if args.previous_tag:
        fields.append(f'previous_tag_name={args.previous_tag}')
    generated = gh_api(f'repos/{args.repo}/releases/generate-notes', *fields)['body']

    pr_url = re.compile(rf'https://github\.com/{re.escape(args.repo)}/pull/(\d+)')
    numbers = list(dict.fromkeys(int(n) for n in pr_url.findall(generated)))

    highlights = []
    for number in numbers:
        try:
            pr = gh_api(f'repos/{args.repo}/pulls/{number}')
        except subprocess.CalledProcessError as e:
            # e.g. a PR whose author account was deleted: keep going, it still appears in the generated list
            print(f'warning: could not read #{number}: {e.stderr.strip()}', file=sys.stderr)
            continue
        text = release_notes(pr.get('body'))
        if text:
            # keep multi-line notes inside their list item
            text = '\n'.join(('  ' + line).rstrip() for line in text.splitlines()).lstrip()
            highlights.append(f'- {text} (#{number})')

    out = []
    if highlights:
        out += ['## Highlights', '', *highlights, '']
    out.append(generated)
    sys.stdout.write('\n'.join(out).rstrip() + '\n')


if __name__ == '__main__':
    main()
