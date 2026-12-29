'use strict';
// What Claude's session list shows next to a session: PR merged/open/draft/closed, or commits with no PR.
const { execFile } = require('child_process');

const run = (cmd, args) => new Promise((res) => {
  execFile(cmd, args, { timeout: 10000, windowsHide: true }, (err, out) => res(err ? null : out.trim()));
});

/** @returns {{git: string|null, pr: number|null}} [known] is the PR this session last had, so it survives a switch back to main. */
async function gitState(cwd, known, exec = run) {
  // -C instead of a spawn cwd: Windows would otherwise pick up a git.exe or gh.exe lying in the project folder.
  const git = (...a) => exec('git', ['-C', cwd, '-c', 'core.fsmonitor=false', ...a]);
  const branch = await git('branch', '--show-current');
  if (branch === null) return { git: null, pr: null }; // not a repo
  const url = await git('remote', 'get-url', 'origin');
  const base = (await git('rev-parse', '--abbrev-ref', 'origin/HEAD')) || 'origin/main';
  const ahead = Number(await git('rev-list', '--count', base + '..HEAD')) || 0;
  const view = async (ref) => {
    if (!url) return null;
    try { return JSON.parse(await exec('gh', ['pr', 'view', String(ref), '-R', url, '--json', 'number,state,isDraft,headRefOid'])); } catch { return null; }
  };
  const badge = (p) => (p.state === 'MERGED' ? 'merged' : p.state === 'CLOSED' ? 'closed' : p.isDraft ? 'draft' : 'open');

  const own = branch && 'origin/' + branch !== base ? await view(branch) : null;
  if (own) {
    // new commits on top of a finished PR are no longer "merged"
    const moved = own.state !== 'OPEN' && ahead > 0 && (await git('rev-parse', 'HEAD')) !== own.headRefOid;
    return { git: moved ? 'committed' : badge(own), pr: own.number };
  }
  // shortcut: offline, a branch with a PR reads as "committed" until gh answers again
  if (ahead > 0) return { git: 'committed', pr: known };
  const last = known ? await view(known) : null;
  return { git: last ? badge(last) : null, pr: known };
}

module.exports = { gitState };
