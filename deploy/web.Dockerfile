# 前端：建置一次靜態檔，cover 目標跑封面服務，caddy 目標帶著靜態檔當對外入口
FROM node:26-slim AS build
# Node 25 起不再內建 corepack，直接裝和 lockfile 相同版本的 pnpm
RUN npm install -g pnpm@12.29.0
WORKDIR /web
COPY web/package.json web/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
COPY web ./
RUN pnpm build && pnpm prune --prod

FROM node:26-slim AS cover
WORKDIR /web
COPY --from=build /web/node_modules node_modules
COPY --from=build /web/dist dist
COPY web/package.json web/cover.ts web/og.ts ./
COPY web/public/icon.png public/icon.png
USER node
EXPOSE 8081
CMD ["node", "cover.ts"]

FROM caddy:2-alpine AS caddy
COPY --from=build /web/dist /srv
