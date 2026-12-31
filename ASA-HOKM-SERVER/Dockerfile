# Build context = project root (ASA-HOKM/). Backend imports ../../shared-engine,
# so the image preserves the backend/ + shared-engine/ layout.
FROM node:20-alpine
WORKDIR /app/backend
COPY backend/package*.json ./
RUN npm ci --omit=dev || npm install --omit=dev
COPY backend/src ./src
COPY backend/smoke-test.mjs ./smoke-test.mjs
COPY shared-engine /app/shared-engine
COPY admin-panel /app/admin-panel
COPY playable-web/ASA-HOKM-playable.html /app/playable-web/ASA-HOKM-playable.html
ENV NODE_ENV=production PORT=4310
EXPOSE 4310
USER node
CMD ["node", "src/server.mjs"]
