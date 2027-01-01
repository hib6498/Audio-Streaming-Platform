// Starts the whole backend in Docker, runs the smoke test against it and removes it again.
// KEEP_STACK=1 leaves the containers running for debugging.
import {execFileSync} from "node:child_process";
import {mkdirSync, rmSync, writeFileSync} from "node:fs";
import {fileURLToPath} from "node:url";
import {createConfig} from "./config.mjs";

const frontend = fileURLToPath(new URL("..", import.meta.url));
const root = fileURLToPath(new URL("../..", import.meta.url));
const work = fileURLToPath(new URL(".run/", import.meta.url));
const configRepo = `${work}config-repo`;

const {env, files} = createConfig(configRepo);

rmSync(work, {recursive: true, force: true});
mkdirSync(configRepo, {recursive: true});
for (const [name, content] of Object.entries(files)) writeFileSync(`${configRepo}/${name}`, content);
const git = (...args) => execFileSync("git", ["-C", configRepo, ...args], {stdio: "inherit"});
git("init", "--quiet", "--initial-branch=main");
git("add", ".");
git("-c", "user.name=smoke", "-c", "user.email=smoke@example.com", "commit", "--quiet", "-m", "config");
writeFileSync(
    `${work}env`,
    Object.entries(env).map(([key, value]) => `${key}=${value}`).join("\n"),
);

const run = (command, args, options = {}) =>
    execFileSync(command, args, {
        cwd: root,
        stdio: "inherit",
        // variables already set in the shell would otherwise win over the generated file
        env: {...process.env, ...env},
        ...options,
    });

const compose = (...args) =>
    run("docker", [
        "compose",
        // a project of its own, so that removing volumes cannot touch development data
        "--project-name", "ripple-smoke",
        "--env-file", `${work}env`,
        "-f", "docker-compose.yml",
        "-f", "docker-compose.services.yml",
        "-f", "frontend/smoke/compose.smoke.yml",
        ...args,
    ]);

const waitFor = async (url) => {
    const deadline = Date.now() + 5 * 60_000;
    for (; ;) {
        try {
            const response = await fetch(url, {signal: AbortSignal.timeout(5000)});
            if (response.ok) return console.log(`ready: ${url}`);
        } catch {
            // not listening yet
        }
        if (Date.now() > deadline) throw new Error(`Timed out waiting for ${url}`);
        await new Promise((done) => setTimeout(done, 3000));
    }
};

// the browser uploads straight to storage from the app's origin
const allowBrowserUploads = `
import boto3, os
s3 = boto3.client("s3", endpoint_url=os.environ["S3_ENDPOINT"], region_name=os.environ["S3_REGION"],
    aws_access_key_id=os.environ["S3_ACCESS_KEY"], aws_secret_access_key=os.environ["S3_SECRET_KEY"])
s3.put_bucket_cors(Bucket=os.environ["S3_BUCKET"], CORSConfiguration={"CORSRules": [{
    "AllowedOrigins": ["http://localhost:5173"], "AllowedMethods": ["GET", "HEAD", "PUT"],
    "AllowedHeaders": ["*"], "ExposeHeaders": ["ETag"]}]})
`;

const start = async () => {
    compose("up", "-d", "--build", "--wait", "postgres", "rabbit-mq", "garage", "redis");

    for (const database of ["audio_service", "auth_service", "engagement_service"]) {
        compose("exec", "-T", "postgres", "psql", "-U", env.POSTGRES_USER, "-c", `CREATE DATABASE ${database}`);
    }
    for (const bucket of ["music-store", "music-store-assets"]) {
        try {
            compose("exec", "-T", "garage", "/garage", "bucket", "create", bucket);
        } catch {
            // Garage creates the default bucket itself; a real problem also fails the next command
        }
        compose(
            "exec", "-T", "garage", "/garage", "bucket", "allow",
            "--read", "--write", "--owner", bucket, "--key", env.GARAGE_DEFAULT_ACCESS_KEY,
        );
    }

    compose("up", "-d", "--build", "config-server");
    await waitFor("http://localhost:8888/application/default");

    // built one at a time: parallel dependency downloads can run into Gradle's network timeout
    for (const name of ["auth-service", "audio-service", "engagement-service", "gateway"]) {
        compose("build", name);
    }
    compose("up", "-d", "auth-service", "audio-service", "engagement-service", "gateway");
    for (const port of [8081, 8091, 8101, 8001]) {
        await waitFor(`http://localhost:${port}/actuator/health/readiness`);
    }

    // last: it attaches to queues that the audio service creates
    compose("up", "-d", "--build", "transcoder");
    compose("run", "--rm", "--no-deps", "-T", "transcoder", "/app/.venv/bin/python", "-c", allowBrowserUploads);
};

try {
    // leftovers of an interrupted run would make creating the databases fail
    compose("down", "--volumes", "--remove-orphans");
    await start();
    run("npx", ["playwright", "test", "-c", "smoke/playwright.config.ts"], {cwd: frontend});
} catch (error) {
    console.error(error.message);
    process.exitCode = 1;
} finally {
    // only the Spring services; printed before "down" removes the containers
    try {
        compose(
            "logs", "--no-color", "--tail", "150",
            "config-server", "auth-service", "audio-service", "engagement-service", "gateway", "transcoder",
        );
    } catch {
        // Docker itself is unavailable, which the first error already says
    }
    if (process.env.KEEP_STACK !== "1") {
        try {
            compose("down", "--volumes", "--remove-orphans");
        } catch {
            process.exitCode = 1;
        }
    }
}
