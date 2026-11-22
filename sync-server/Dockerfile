FROM python:3.12-alpine
RUN adduser -D -u 10001 app && mkdir -p /data /app && chown app /data
COPY server.py /app/server.py
USER app
ENV DB_PATH=/data/visited.db PORT=8790 PYTHONUNBUFFERED=1
EXPOSE 8790
HEALTHCHECK --interval=60s --timeout=5s CMD wget -qO- http://127.0.0.1:8790/health || exit 1
CMD ["python", "/app/server.py"]
