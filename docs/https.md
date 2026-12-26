# Https and reverse proxies

The map works over plain http, but give it https. Browsers then use HTTP/2, which loads the map faster from far away and lets people open any number of map tabs. The files are about a seventh smaller as well, as browsers take brotli only over https. The server makes those files by itself, as soon as the first visitor has come over https; they take up almost as much space on disk again as the map. That needs Linux or Windows on a usual processor; anywhere else the map stays with gzip. If the log says that brotli does not work, Java may not be allowed to run files from its temporary folder: name another one with `-Dcom.aayushatharva.brotli4j.native.workdir=<folder>`. With plain http the seventh tab waits for ever. Safari also runs the map several times slower without https.

There are three ways. Pick the first one that you can use.

After any change to `settings.yml`, `/prettymap reload` is enough. The map moves to its new address at once. If that does not work, it stays at the old one and says why.

## Cloudflare

For servers whose website is on Cloudflare already, also when your host runs nothing but Minecraft for you.

1. In Cloudflare, under SSL/TLS, Origin Server, create a certificate for `map.example.com`. Save its two parts next to your server as `map-cert.pem` and `map-key.pem`.
2. Name them in `settings.yml`:

   ```yaml
   certificate: map-cert.pem
   certificate-key: map-key.pem
   ```

3. Under DNS, add `map` with the address of your server, and leave the proxy on.
4. Under Rules, Origin Rules, send `map.example.com` to the port of the map, 8110.
5. Under SSL/TLS, set the encryption to Full (strict).

Cloudflare then also keeps copies of the map's files, so your server sends out less.

## Caddy

For a computer on which you can run other programs. Caddy gets and renews the certificate by itself. This is the whole `Caddyfile`:

```
map.example.com {
	reverse_proxy h2c://127.0.0.1:8110
}
```

Set `address: 127.0.0.1` in `settings.yml`, so that nobody gets past Caddy. If Caddy runs on another computer, protect the way between the two.

The map can also live in a folder of a website:

```
example.com {
	redir /map /map/
	handle_path /map/* {
		reverse_proxy h2c://127.0.0.1:8110
	}
}
```

## nginx

```nginx
location /map/ {
    proxy_pass http://127.0.0.1:8110/;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
}
```

nginx has to allow HTTP/2 for its visitors: `http2 on;` next to `listen 443 ssl;`.

## A certificate of your own

Without anything in front, name the files of your certificate in `settings.yml`, such as those that certbot makes:

```yaml
certificate: /etc/letsencrypt/live/map.example.com/fullchain.pem
certificate-key: /etc/letsencrypt/live/map.example.com/privkey.pem
```

The Minecraft server has to be allowed to read both. A renewed certificate is taken within an hour, without a restart. Who comes to the port with plain http is sent on to https.
