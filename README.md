# 집사자

소득, 모은 돈, 기존 대출을 넣으면 살 수 있는 집값의 상한을 보여 주는 아이폰용 웹앱입니다.

| 폴더 | 내용 |
| --- | --- |
| `core` | 대출 규제(LTV, DSR, 집값별 한도)와 세금 계산. 순수 Java |
| `web` | `core`를 [TeaVM](https://teavm.org/)으로 JavaScript로 바꾸는 입구 |
| `collector` | 국토교통부 아파트 매매 실거래가를 JSON으로 모으는 배치 |
| `site` | 화면(HTML, CSS, JavaScript) |

## 실행

Java 21과 Maven이 필요합니다.

```sh
./build.sh                                  # 테스트 후 dist/ 생성
DATA_GO_KR_KEY=... java -cp collector/target/classes kr.jipsaja.collector.Main dist/data
python3 -m http.server -d dist              # http://localhost:8000
```

실거래가 자료가 없어도 예산 계산은 동작합니다.

## 배포

`main`에 올리거나 매일 오전 6시(한국 시간)가 되면 GitHub Actions가 자료를 모아 GitHub Pages에 배포합니다.

1. 저장소 Settings > Pages > Source를 **GitHub Actions**로 바꿉니다.
2. [아파트 매매 실거래가 자료](https://www.data.go.kr/data/15126469/openapi.do)를 활용신청하고, 받은 키를 저장소 Secrets에 `DATA_GO_KR_KEY`로 넣습니다.

## 규제가 바뀌면

- LTV, 스트레스 금리: `core`의 `Area`, `RateType`
- 집값별 한도, DSR, 기준일: `core`의 `Calculator`
- 규제지역 지정: `collector/src/main/resources/regions.csv`와 `site/app.js`의 `AREAS`

지방 스트레스 금리 0.75%p는 2027년 6월 30일까지입니다. 소득은 사용자의 기기에만 저장됩니다.
