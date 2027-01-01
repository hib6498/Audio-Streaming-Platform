// Throwaway settings and secrets for one run of the stack. Nothing here is reused.
import { generateKeyPairSync, randomBytes } from "node:crypto";

const hex = (bytes) => randomBytes(bytes).toString("hex");
const indent = (pem) => pem.trim().replace(/^/gm, "    ");

export const createConfig = (configRepoPath) => {
  const env = {
    ENCRYPT_KEY: hex(32),
    CONFIG_REPO_PATH: configRepoPath,
    GARAGE_DEFAULT_ACCESS_KEY: `GK${hex(12)}`,
    GARAGE_DEFAULT_SECRET_KEY: hex(32),
    POSTGRES_USER: "guest",
    POSTGRES_PASSWORD: "guest",
  };
  const clientSecret = hex(32);
  const { publicKey, privateKey } = generateKeyPairSync("rsa", {
    modulusLength: 3072,
    publicKeyEncoding: { type: "spki", format: "pem" },
    privateKeyEncoding: { type: "pkcs8", format: "pem" },
  });

  const storage = `
spring:
  servlet:
    multipart:
      max-file-size: 5MB
      max-request-size: 6MB
  cloud:
    aws:
      region:
        static: garage
      credentials:
        access-key: ${env.GARAGE_DEFAULT_ACCESS_KEY}
        secret-key: ${env.GARAGE_DEFAULT_SECRET_KEY}
      s3:
        endpoint: http://garage:3900
        path-style-access-enabled: true
  jpa:
    hibernate:
      ddl-auto: validate
`;
  const service = (managementPort) => `
server:
  servlet:
    context-path: /api/v1
management:
  server:
    port: ${managementPort}
  endpoint:
    health:
      probes:
        enabled: true
      group:
        readiness:
          include: readinessState,db
`;

  const files = {
    "application.yml": `
spring:
  datasource:
    username: ${env.POSTGRES_USER}
    password: ${env.POSTGRES_PASSWORD}
    driver-class-name: org.postgresql.Driver
  rabbitmq:
    host: rabbit-mq
    port: 5672
    username: guest
    password: guest
    publisher-confirm-type: simple
rsa:
  public-key: |
${indent(publicKey)}
`,
    "auth-microservice.yml": `${storage}${service(8081)}
s3:
  assets-bucket: music-store-assets
rsa:
  private-key: |
${indent(privateKey)}
ACCESS_TOKEN_EXPIRATION: 15
REFRESH_TOKEN_EXPIRATION: 7
# the app is served over plain HTTP here
REFRESH_COOKIE_SECURE: false
AUDIO_SERVICE_CLIENT_SECRET: ${clientSecret}
`,
    "audio-microservice.yml": `${storage}${service(8091)}
s3:
  track-bucket: music-store
  assets-bucket: music-store-assets
CLIENT_ID: audio-service
CLIENT_SECRET: ${clientSecret}
spring.jpa.open-in-view: false
`,
    // the other settings are in the service's own application.yml
    "engagement-microservice.yml": `
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/engagement_service
`,
  };

  return { env, files };
};
