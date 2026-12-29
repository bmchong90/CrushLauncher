'use strict';

const art = [
  ' █████╗  ██████╗ ███████╗███╗   ██╗████████╗    ██╗  ██╗██╗   ██╗██████╗ ',
  '██╔══██╗██╔════╝ ██╔════╝████╗  ██║╚══██╔══╝    ██║  ██║██║   ██║██╔══██╗',
  '███████║██║  ███╗█████╗  ██╔██╗ ██║   ██║       ███████║██║   ██║██████╔╝',
  '██╔══██║██║   ██║██╔══╝  ██║╚██╗██║   ██║       ██╔══██║██║   ██║██╔══██╗',
  '██║  ██║╚██████╔╝███████╗██║ ╚████║   ██║       ██║  ██║╚██████╔╝██████╔╝',
  '╚═╝  ╚═╝ ╚═════╝ ╚══════╝╚═╝  ╚═══╝   ╚═╝       ╚═╝  ╚═╝ ╚═════╝ ╚═════╝ ',
];

function banner(port, desktop, out = process.stdout) {
  const mode = desktop ? 'Codex  /  Claude Code  /  T3 Code' : 'Local hooks';
  if (!out.isTTY) return 'Agent Hub listening on port ' + port + ' | ' + mode;
  const width = out.columns || 80;
  const color = !('NO_COLOR' in process.env) && out.hasColors?.(1 << 24);
  const reset = color ? '\x1b[0m' : '';
  const ink = (r, g, b) => color ? '\x1b[38;2;' + [r, g, b].join(';') + 'm' : '';
  const rows = width >= 77 ? art : width >= 49 ?
    [...art.map(s => s.slice(0, 44)), '', ...art.map(s => s.slice(48))] : ['AGENT HUB'];
  const logo = rows.map(row => '  ' + [...row].map((c, i) => {
    if (c === ' ' || !color) return c;
    const t = i / row.length;
    const k = c === '█' ? 1 : 0.56;
    return ink(Math.round((95 - 7*t)*k), Math.round((151 + 79*t)*k), Math.round((255 - 47*t)*k)) + c;
  }).join('') + reset).join('\n');
  const status = '  ' + ink(97, 229, 181) + '● Online' + reset + '   Port ' + port;
  return '\n' + logo + '\n\n' + status + (width >= 60 ? '    ' : '\n  ') + ink(166, 180, 200) + mode + reset + '\n';
}

module.exports = { banner };
