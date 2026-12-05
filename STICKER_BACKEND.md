# Kebutuhan backend Sticker (https://nexrify.biz.id)

Hasil audit klien (v36): `/api/auth`, `/api/user`, `/api/chat`, `/api/donate`, `/api/song-comments`,
`/api/release`, `/api/mailbox` sudah dipakai. **Tidak ada endpoint `/api/stickers`** dan source backend
tidak ada di zip app, jadi endpoint di bawah belum bisa diaudit/dibuat. Klien (`data/sticker/StickerApi.kt`)
sudah memakai kontrak ini; selama server belum punya, UI menampilkan "endpoint belum tersedia", bukan data tiruan.

Auth: header `Authorization: Bearer <token>` (sama seperti /api/user). Respons selalu `{ok:true,...}` atau
`{ok:false, code, error}`. Author/username TIDAK dikirim klien: server mengambilnya dari token dan menyimpannya permanen.

- `GET  /api/stickers?category=Popular|New|Trending|Funny|Anime|Reaction|Cute|Meme|Custom&q=&cursor=&limit=24`
  -> `{ok, items:[{id,name,authorId,authorName,authorUsername,pack,category,createdAt,url,thumbUrl,saves}], next}`
- `POST /api/stickers` multipart (`name`,`pack`,`category`,`file`) -> `{ok, sticker:{...}}`
  Validasi: PNG/WebP saja (cek magic bytes), maks 512 KB, 512x512, rate limit per akun, simpan ke object storage (bukan DB), buat thumbnail.
- `DELETE /api/stickers/<id>` hanya pemilik; `POST /api/stickers/report {id,reason}` -> antrean moderasi.
- Popular/New/Trending dihitung server (saves, waktu, kenaikan saves).
