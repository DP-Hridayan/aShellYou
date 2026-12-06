FROM golang:1.23-alpine AS builder
WORKDIR /app
COPY go.mod .
COPY main.go .
RUN go mod tidy && CGO_ENABLED=0 go build -ldflags="-s -w" -o /relay .

FROM gcr.io/distroless/static-debian12
COPY --from=builder /relay /relay
EXPOSE 8080 8081/udp
ENTRYPOINT ["/relay"]
