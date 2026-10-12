# 릴리스(R8) 규칙. 라이브러리(Hilt, Room, kotlinx.serialization, Play Billing, ML Kit, Connect IQ)는
# 각자 consumer 규칙을 가져온다. 여기에는 이 앱에만 해당하는 것만 둔다.

# 크래시 리포트에서 줄 번호를 읽을 수 있게 한다.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 도메인 모델은 JSON 으로 디스크(체크포인트·대회 기록·템플릿)에 남는다. 직렬화기는
# kotlinx.serialization 규칙이 지키지만, enum 이름이 저장 값이므로 이름을 그대로 둔다.
-keepclassmembers enum com.bbdyno.hyroxsim.core.domain.** { *; }
