// 最小 WebDAV 服务器（仅用于本地验证 CineWall 的 webdav 模式）
// 支持：PROPFIND(Depth 0/1)、GET(含 Range)、HEAD、Basic 认证
// 用法：node scripts/mock-dav.mjs "D:/code/film-play/sample-media"

import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'

const ROOT = path.resolve(process.argv[2] || 'sample-media')
const PORT = Number(process.env.MOCK_DAV_PORT || 5244)
const USER = process.env.MOCK_DAV_USER || 'admin'
const PASS = process.env.MOCK_DAV_PASS || 'pwd'

const VIDEO_EXT = new Set(['mp4', 'mkv', 'avi', 'ts', 'm2ts', 'mov', 'wmv', 'flv', 'webm', 'm4v'])

const xmlEscape = (s) =>
  String(s).replace(/[<>&"']/g, (c) => ({ '<': '&lt;', '>': '&gt;', '&': '&amp;', '"': '&quot;', "'": '&apos;' }[c]))

const encodePath = (p) => p.split('/').map((s) => encodeURIComponent(s)).join('/')

function entry(href, stat) {
  const isDir = stat.isDirectory()
  const size = isDir ? 0 : stat.size
  return (
    '<D:response><D:href>' + xmlEscape(href) + '</D:href><D:propstat><D:prop>' +
    '<D:resourcetype>' + (isDir ? '<D:collection/>' : '') + '</D:resourcetype>' +
    '<D:getcontentlength>' + size + '</D:getcontentlength>' +
    '<D:getlastmodified>' + new Date(stat.mtimeMs).toUTCString() + '</D:getlastmodified>' +
    '</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>'
  )
}

function multistatus(entries) {
  return '<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:">' + entries.join('') + '</D:multistatus>'
}

function authorized(req) {
  const header = req.headers.authorization || ''
  if (!header.startsWith('Basic ')) return false
  const [u, p] = Buffer.from(header.slice(6), 'base64').toString('utf8').split(':')
  return u === USER && p === PASS
}

const server = http.createServer((req, res) => {
  if (!authorized(req)) {
    res.writeHead(401, { 'WWW-Authenticate': 'Basic realm="mock"' })
    res.end()
    return
  }

  const urlPath = decodeURIComponent(req.url.split('?')[0])
  const rel = urlPath.replace(/^\/dav/, '') || '/'
  const abs = path.join(ROOT, rel)

  if (req.method === 'PROPFIND') {
    let stat
    try {
      stat = fs.statSync(abs)
    } catch {
      res.writeHead(404).end()
      return
    }
    const depth = req.headers.depth || '1'
    const cleanRel = rel === '/' ? '' : rel
    const baseHref = '/dav' + encodePath(cleanRel)
    const entries = [entry(stat.isDirectory() ? baseHref + '/' : baseHref, stat)]

    if (stat.isDirectory() && depth !== '0') {
      for (const name of fs.readdirSync(abs)) {
        const childAbs = path.join(abs, name)
        const childStat = fs.statSync(childAbs)
        if (childStat.isDirectory()) {
          entries.push(entry(baseHref + '/' + encodeURIComponent(name) + '/', childStat))
        } else {
          const ext = name.split('.').pop().toLowerCase()
          if (VIDEO_EXT.has(ext)) entries.push(entry(baseHref + '/' + encodeURIComponent(name), childStat))
        }
      }
    }
    const body = multistatus(entries)
    res.writeHead(207, { 'Content-Type': 'application/xml; charset=utf-8', 'Content-Length': Buffer.byteLength(body) })
    res.end(body)
    return
  }

  if (req.method === 'GET' || req.method === 'HEAD') {
    let stat
    try {
      stat = fs.statSync(abs)
    } catch {
      res.writeHead(404).end()
      return
    }
    const range = req.headers.range
    const type = 'video/' + (path.extname(abs).slice(1) || 'mp4')
    if (range) {
      const m = /bytes=(\d*)-(\d*)/.exec(range)
      const start = m && m[1] ? Number(m[1]) : 0
      const end = m && m[2] ? Number(m[2]) : stat.size - 1
      res.writeHead(206, {
        'Content-Type': type,
        'Accept-Ranges': 'bytes',
        'Content-Range': `bytes ${start}-${end}/${stat.size}`,
        'Content-Length': end - start + 1
      })
      if (req.method === 'HEAD') return res.end()
      fs.createReadStream(abs, { start, end }).pipe(res)
      return
    }
    res.writeHead(200, { 'Content-Type': type, 'Accept-Ranges': 'bytes', 'Content-Length': stat.size })
    if (req.method === 'HEAD') return res.end()
    fs.createReadStream(abs).pipe(res)
    return
  }

  res.writeHead(405).end()
})

server.listen(PORT, '127.0.0.1', () => {
  console.log(`mock dav on http://127.0.0.1:${PORT}/dav  root=${ROOT}`)
})