# واجهة الخادم

التشغيل:
```bash
./gradlew :server:run -PskipAndroid            # من جذر المستودع
docker build -f server/Dockerfile -t safe-road . && docker run -p 8080:8080 safe-road
```
متغيرات البيئة: `PORT` (8080)، و`SAFE_ROAD_DATA` (مجلد `data`). التطبيق يقبل عنوان **https** فقط، فضع الخادم خلف وكيل عكسي بشهادة (مثل Caddy).
يوجد حد عام 120 طلباً في الدقيقة، ولا مصادقة: لا تعرضه للعموم دون حماية.

## `GET /health`
`{"status":"ok","roads":382949,"places":49279}`

## `POST /v1/route`
```json
{"from":{"lat":31.9516,"lon":35.934},"to":{"lat":32.014,"lon":35.873},
 "avoid":{"highways":true,"mainRoads":true,"secondaryRoads":false,"tunnels":true,"bridges":false,"strict":true,"roundabouts":false,"blocked":[]},
 "heading":null}
```
`avoid` و`heading` (اتجاه السيارة بالدرجات) اختياريان. `blocked` نقاط على شوارع يريد المستخدم تجنبها، بحد
أقصى 100. الرد: `points`، `meters`، `seconds`، `exposures` (المقاطع التي تعذر تجنبها)، `steps`.

| الرمز | المعنى |
|---|---|
| 400 `invalid_request` | طلب غير صالح |
| 404 `no_route` | لا يوجد طريق |
| 422 `origin_off_network` / `destination_off_network` | النقطة بعيدة عن أي شارع |
| 429 | تجاوز حد الطلبات |

## `GET /v1/search?q=الزرقاء&lat=31.95&lon=35.91`
حتى 20 مكاناً. `lat` و`lon` اختياريان لترتيب الأقرب.

## `GET /v1/rest-stops?lat=31.95&lon=35.91`
أقرب 5 أماكن وقوف هادئة ضمن 3 كم (لا يحيط بها طريق سريع أو رئيسي أو نفق).
