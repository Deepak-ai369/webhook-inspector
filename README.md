# webhook-inspector

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Testing webhooks locally means guessing what Stripe or GitHub actually sent. This is a tiny local server that records every webhook it receives and lets you replay one to your own app as many times as you want.

- `ANY /hook/<anything>`: captures method, path, headers and body
- `GET /requests`: JSON list of everything captured
- `DELETE /requests`: clears all captures and returns 204, even if empty. New captures get fresh IDs so old replay links stay invalid.
- `POST /replay/<id>?target=<url>`: re-sends request `<id>` to `<url>`

Data is kept in memory only. To receive webhooks from the internet, put a tunnel (for example ngrok) in front of it. No dependencies, Java 11+.

## Run

```bash
mkdir out && javac -d out src/main/java/dev/deepak/webhook/WebhookInspector.java
java -cp out dev.deepak.webhook.WebhookInspector 8080

curl -X POST -H 'Content-Type: application/json' -d '{"event":"paid"}' localhost:8080/hook/stripe
curl localhost:8080/requests
curl -X POST "localhost:8080/replay/1?target=http://localhost:3000/webhooks"
```

## License

MIT, see [LICENSE](LICENSE).
