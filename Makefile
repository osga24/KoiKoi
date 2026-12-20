# 開發用：make dev 一次開後端、前端、封面服務（Ctrl+C 全部停止），make tunnel 把前端開到 https://koi.ga24.me
# 後端在 Docker 裡用 JDK 25 執行，電腦不用裝 Java；設定寫在 .env（範例見 .env.example）
SHELL := bash
.PHONY: dev server web cover tunnel

dev:
	$(MAKE) -j3 server web cover

# .env 只傳有填值的行：空白的 SPRING_MAIL_HOST 會讓後端以為有 SMTP；資料庫用命令列參數，蓋過 .env 的正式環境設定
server:
	docker compose up -d --wait postgres
	mkdir -p $(HOME)/.gradle
	PORT=$$(docker compose port postgres 5432 | sed 's/.*://'); \
	docker run --rm --init --name koikoi-server --network host -u $$(id -u):$$(id -g) \
		-v "$(CURDIR)":/work -w /work -v $(HOME)/.gradle:/gh -e GRADLE_USER_HOME=/gh \
		--env-file <(grep -sE '^[A-Z0-9_]+=.+' .env) \
		gradle:9.9.4-jdk25 gradle :server:bootRun --no-daemon \
		"--args=--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:postgresql://localhost:$$PORT/koikoi --spring.datasource.username=koikoi --spring.datasource.password=koikoi"

web:
	cd web && pnpm dev

cover:
	cd web && pnpm cover

tunnel:
	cd web && pnpm tunnel
