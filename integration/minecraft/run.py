#!/usr/bin/env python3
"""Run the built plugin + test-only harness in real, disposable Minecraft servers."""
from __future__ import annotations

import argparse
import hashlib
import http.server
import ssl
import threading
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import uuid
import zipfile

AGENT = "Structory-E2E/1.0 (https://github.com/andreadada-dev/Structory-Free)"
HERE = Path(__file__).resolve().parent
SERVER_API = "https://fill.papermc.io/v3/projects"


def run(*args, **kwargs):
    return subprocess.run([str(x) for x in args], check=True, **kwargs)


def download(url: str, dest: Path):
    run("curl", "--fail", "--location", "--silent", "--show-error", "--retry", "4",
        "--retry-all-errors", "--connect-timeout", "20", "--max-time", "300",
        "--user-agent", AGENT, "--output", dest, url)


def server_jar(platform: str, version: str, cache: Path) -> Path:
    cache.mkdir(parents=True, exist_ok=True)
    jar = cache / f"{platform}-{version}.jar"
    if jar.exists():
        if not zipfile.is_zipfile(jar):
            raise RuntimeError(f"Cached server is not a JAR: {jar}")
        print(f"Using cached {jar.name}", flush=True)
        return jar
    if platform == "spigot":
        workspace = cache / f"buildtools-{version}"
        workspace.mkdir(exist_ok=True)
        tools = workspace / "BuildTools.jar"
        download("https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar", tools)
        # Spigot distributes build tooling, not prebuilt server JARs.
        run("java", "-Xmx2G", "-jar", tools, "--rev", version, cwd=workspace, timeout=1800)
        built = workspace / f"spigot-{version}.jar"
        if not built.is_file():
            raise RuntimeError(f"BuildTools produced no {built.name}")
        shutil.copy2(built, jar)
    else:
        response = cache / f"{platform}-{version}-builds.json"
        download(f"{SERVER_API}/{platform}/versions/{version}/builds", response)
        builds = json.loads(response.read_text())
        if not isinstance(builds, list):
            raise RuntimeError(f"Unexpected download API response: {builds}")
        stable = [b for b in builds if b.get("channel") == "STABLE" and b.get("downloads", {}).get("server:default")]
        if not stable:
            # Some historical Folia lines were only released as alpha/beta.
            # Keep those rows explicitly labelled rather than inventing stable builds.
            if platform == "folia" and version != "26.3":
                stable = [b for b in builds if b.get("downloads", {}).get("server:default")]
            if not stable:
                raise RuntimeError(f"No downloadable {platform} build for {version}; do not count as a pass")
        build = max(stable, key=lambda b: b["id"])
        info = build["downloads"]["server:default"]
        download(info["url"], jar)
        expected = info.get("checksums", {}).get("sha256")
        if not expected or hashlib.sha256(jar.read_bytes()).hexdigest().lower() != expected.lower():
            jar.unlink(missing_ok=True)
            raise RuntimeError("Missing or incorrect official server SHA256")
        print(f"Selected {platform} {version} build {build['id']} ({build['channel']}), SHA256 {expected}", flush=True)
    if not zipfile.is_zipfile(jar):
        raise RuntimeError("Downloaded server is not a valid JAR")
    return jar


def offline_uuid(username: str) -> str:
    return str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + username).encode()).digest(), version=3))


def fixture(key: str, material: str, options: str = "") -> str:
    return f'''{key}:
  name: "{key}"
  check-block: {material}
  orientation: false
  options:
{options}    crafting:
      recipe: ["e2e_recipe"]
      recipes: ["e2e_recipe"]
      recipe-group: ["E2E"]
      recipe-slots:
        offsets:
          - "-1 0 0"
          - "1 0 0"
  layout:
    levels:
      level0:
        level: 0
        type: STANDARD
        checkers:
          types:
            X: STONE
            D: {material}
          main:
            - "*X*"
            - "*D*"
            - "*X*"
'''


RECIPE = '''e2e_recipe:
  name: e2e_recipe
  group: E2E
  discovers: e2e_recipe
  ingredients:
    first:
      type: item
      material: APPLE
    second:
      type: item
      material: NETHER_WART
  result:
    reward:
      type: item
      offset: "0 0 0"
      item:
        material: DIAMOND
'''


def prepare(root: Path, plugin: Path, harness: Path, edition: str, port: int):
    plugins = root / "plugins"
    plugins.mkdir()
    shutil.copy2(plugin, plugins / "Structory.jar")
    shutil.copy2(harness, plugins / "Structory-E2E.jar")
    data = plugins / "Structory"
    data.mkdir()
    # Copy standard structure/recipe YAMLs because the test adds new files in
    # these directories. Version-specific display resources remain untouched:
    # their initial extraction MUST happen via the production DadaConfig code.
    with zipfile.ZipFile(plugin) as source:
        for name in source.namelist():
            if name.startswith(("structures/", "recipes/")) and name.endswith(".yml") and ".." not in Path(name).parts:
                target = data / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(source.read(name))
        config = source.read("config.yml").decode()
        config = re.sub(r"(?m)^(\s*enable:\s*)true(\s*(?:#.*)?)$", r"\1false\2", config, count=1)
        (data / "config.yml").write_text(config)
    structures = data / "structures"
    recipes = data / "recipes"
    structures.mkdir(exist_ok=True)
    recipes.mkdir(exist_ok=True)
    content = fixture("e2e_physical", "DIAMOND_BLOCK")
    if edition == "premium":
        content += fixture("e2e_virtual", "EMERALD_BLOCK",
                           "    virtual:\n      enabled: true\n      experimental-crafting: true\n      experimental-auto-crafting: true\n")
        content += fixture("e2e_disabled", "LAPIS_BLOCK",
                           "    virtual:\n      experimental-crafting: true\n      experimental-auto-crafting: true\n")
        content += fixture("e2e_private", "IRON_BLOCK",
                           "    privacy:\n      type: owneronly\n")
        content += """e2e_stress:
  name: "Stress generator"
  check-block: REDSTONE_BLOCK
  orientation: false
  options:
    resources:
      charge:
        capacity: 300
        initial: 300
    storage:
      containers:
        output:
          type: inventory
          key: output
          max: 3
    generator:
      enabled: true
      interval-ticks: 10
      resource: charge
      resource-cost: 100
      outputs:
        copper:
          type: storage
          storage: output
          material: COPPER_INGOT
          amount: 1
  layout:
    levels:
      level0:
        level: 0
        type: STANDARD
        checkers:
          types:
            R: REDSTONE_BLOCK
          main:
            - "R"
"""
    (structures / "e2e.yml").write_text(content)
    (recipes / "e2e.yml").write_text(RECIPE)
    (root / "eula.txt").write_text("eula=true\n")
    (root / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\nwhite-list=true\nenforce-whitelist=true\n"
        "enable-rcon=false\nenable-query=false\nspawn-protection=0\nlevel-type=minecraft:flat\n"
        "generate-structures=false\nview-distance=4\nsimulation-distance=4\nmax-players=24\n"
        "allow-nether=false\nspawn-monsters=false\nspawn-animals=false\n"
        "difficulty=peaceful\nmotd=Structory CI test server\n")
    names = ["E2EAlice", "E2EBob"] + ([f"E2ELicense{i:02d}" for i in range(19)] if edition == "premium" else [])
    (root / "whitelist.json").write_text(json.dumps([{"uuid": offline_uuid(name), "name": name} for name in names]))
    (root / "ops.json").write_text(json.dumps([{
        "uuid": offline_uuid("E2EAlice"), "name": "E2EAlice", "level": 4,
        "bypassesPlayerLimit": False
    }]))


def wait_ready(process, log: Path):
    deadline = time.monotonic() + 420
    while time.monotonic() < deadline:
        content = log.read_text(errors="replace")
        if "STRUCTORY_E2E READY" in content and re.search(r'Done \([^)]+\)!', content):
            return
        if process.poll() is not None or "STRUCTORY_E2E FAIL boot" in content:
            break
        time.sleep(2)
    raise RuntimeError("Server failed to start the actual Structory test harness")


def stop(process):
    if process.poll() is None:
        try:
            process.stdin.write("stop\n")
            process.stdin.flush()
            process.wait(timeout=90)
        except (BrokenPipeError, subprocess.TimeoutExpired):
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
    if process.returncode != 0:
        raise RuntimeError(f"Server did not shut down normally: {process.returncode}")


def console_checks(process, log):
    offset = log.stat().st_size
    for command in ["structory preview", "structory performance"]:
        process.stdin.write(command + "\n")
        process.stdin.flush()
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        with log.open("rb") as stream:
            stream.seek(offset)
            output = stream.read().decode(errors="replace")
        if "Structory Preview" in output and "Unknown command" not in output:
            return
        if process.poll() is not None:
            break
        time.sleep(0.5)
    raise RuntimeError("Console preview did not return its catalogue")


def start_license_fixture(root: Path):
    """Loopback HTTPS fixture. Original plugin JAR is unmodified; only the
    test harness injects this endpoint. No production keys or public requests."""
    directory = root / "license-fixture"
    directory.mkdir()
    mode = directory / "mode"
    mode.write_text("online")
    cert, key = directory / "cert.pem", directory / "key.pem"
    run("openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
        "-subj", "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1",
        "-keyout", key, "-out", cert, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    java_home = Path(os.environ["JAVA_HOME"]) if "JAVA_HOME" in os.environ else Path(shutil.which("java")).resolve().parent.parent
    trust = directory / "cacerts"
    shutil.copyfile(java_home / "lib/security/cacerts", trust)
    run("keytool", "-importcert", "-noprompt", "-alias", "structory-e2e", "-file", cert,
        "-keystore", trust, "-storepass", "changeit", stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path != "/health":
                self.send_error(404)
                return
            online = mode.read_text().strip() == "online"
            body = b'{"ok":true}' if online else b'{"error":"unavailable"}'
            self.send_response(200 if online else 503)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, fmt, *values):
            pass

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.load_cert_chain(cert, key)
    server.socket = tls.wrap_socket(server.socket, server_side=True)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    endpoint = f"https://127.0.0.1:{server.server_port}/v1/licenses/verify"
    jvm = [f"-Djavax.net.ssl.trustStore={trust}", "-Djavax.net.ssl.trustStorePassword=changeit",
           f"-Dstructory.e2e.license.url={endpoint}", f"-Dstructory.e2e.license.state={mode}"]
    return server, thread, mode, jvm


def run_server(args, root, jar, port, phase):
    log = root / f"{phase}.log"
    model = root / "plugins/Structory/blockdisplay/generator_1.json"
    before = None
    license_jvm = []
    if args.edition == "premium":
        _, _, mode, license_jvm = args.license_fixture
        mode.write_text("online")
    with log.open("w") as stream:
        process = subprocess.Popen(
            ["java", "-Xms512M", "-Xmx2G", "-Dstructory.e2e=true", *license_jvm,
             f"-Dstructory.e2e.edition={args.edition}", f"-Dstructory.e2e.platform={args.platform}",
             "-jar", str(jar), "nogui"], cwd=root, stdin=subprocess.PIPE, stdout=stream,
            stderr=subprocess.STDOUT, text=True, env={k: v for k, v in os.environ.items() if k != "STRUCTORY_LICENSE_KEY"})
        try:
            wait_ready(process, log)
            console_checks(process, log)
            if args.edition == "premium":
                if not model.is_file():
                    raise RuntimeError("DadaConfig did not extract generator_1.json")
                if phase == "initial":
                    model.write_bytes(model.read_bytes() + b"\n\n ")
                    before = model.read_bytes()
            # No credentials or external server address are provided to clients.
            bot_env = {k: os.environ[k] for k in ("PATH", "HOME", "LANG", "LC_ALL") if k in os.environ}
            run("node", HERE / "bots.cjs", args.version, port, args.edition, phase,
                cwd=HERE, env=bot_env, timeout=480)
            if before is not None and model.read_bytes() != before:
                raise RuntimeError("User-customized generator JSON was overwritten during reload")
        finally:
            if phase == "crash" or phase.startswith("crash-"):
                if process.poll() is None:
                    try:
                        process.wait(timeout=15)
                    except subprocess.TimeoutExpired:
                        stop(process)
                if process.returncode != 75:
                    raise RuntimeError(f"Expected forced storage crash exit 75, got {process.returncode}")
            else:
                stop(process)
    contents = log.read_text(errors="replace")
    if phase == "crash" or phase.startswith("crash-"):
        checkpoint = "storage-debited" if phase == "crash" else phase[len("crash-"):]
        if f"STRUCTORY_E2E CRASH {checkpoint}" not in contents:
            raise RuntimeError(f"Forced exit did not occur at checkpoint {checkpoint}")
    # These conditions invalidate a nominal PASS (including asynchronous errors
    # which the client might not see). Do not fail on unrelated vanilla warnings.
    fatal = re.compile(r"STRUCTORY_E2E FAIL|Error occurred while (?:enabling|disabling) Structory"
                       r"|Could not pass event .* to Structory|(?:ERROR|SEVERE)\]:\s+\[Structory\]|WARN\]:\s+\[Structory\].*\b(?:Exception|Error)\b"
                       r"|Structory reload failed|Thread failed main thread check|Cannot access .*region|not owned by current region"
                       r"|(?:Location|Entity|Global) task for Structory.*generated an exception"
                       r"|ConfigurationSerialization.*AttributeModifier.*deserialization",
                       re.IGNORECASE)
    matches = [line for line in contents.splitlines() if fatal.search(line)]
    if matches:
        print("Matched fatal server log lines:", file=sys.stderr)
        for line in matches[:60]:
            print(line, file=sys.stderr)
        raise RuntimeError("Server log contains plugin or region-scheduler errors")
    if args.edition == "premium" and before is not None:
        return hashlib.sha256(before).hexdigest()
    return None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--platform", choices=["paper", "folia", "spigot"], required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--edition", choices=["free", "premium"], required=True)
    parser.add_argument("--plugin", required=True, type=Path)
    parser.add_argument("--harness", required=True, type=Path)
    parser.add_argument("--cache", type=Path, default=Path.home() / ".cache/structory-e2e")
    parser.add_argument("--work-dir", type=Path, help="Explicit working directory to preserve for debugging")
    parser.add_argument("--keep-work-dir", action="store_true", help="Keep the auto-created disposable world")
    args = parser.parse_args()
    args.plugin = args.plugin.resolve()
    args.harness = args.harness.resolve()
    for jar in [args.plugin, args.harness]:
        if not zipfile.is_zipfile(jar):
            raise RuntimeError(f"Invalid test plugin: {jar}")
    root = args.work_dir.resolve() if args.work_dir else Path(tempfile.mkdtemp(prefix="structory-e2e-"))
    root.mkdir(parents=True, exist_ok=True)
    if any(root.iterdir()):
        raise RuntimeError("Refusing to use a nonempty test directory")
    print(f"Disposable world: {root}", flush=True)
    args.license_fixture = None
    try:
        jar = server_jar(args.platform, args.version, args.cache.resolve())
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        prepare(root, args.plugin, args.harness, args.edition, port)
        if args.edition == "premium":
            args.license_fixture = start_license_fixture(root)
        fingerprint = run_server(args, root, jar, port, "initial")
        run_server(args, root, jar, port, "restart")
        if args.edition == "premium":
            for checkpoint in ("craft-intent", "craft-saved", "resource-intent", "resource-saved", "storage-intent", "storage-saved"):
                run_server(args, root, jar, port, "crash-" + checkpoint)
                run_server(args, root, jar, port, "recover-" + checkpoint)
            run_server(args, root, jar, port, "crash")
            run_server(args, root, jar, port, "recovery")
        if fingerprint:
            model = root / "plugins/Structory/blockdisplay/generator_1.json"
            if hashlib.sha256(model.read_bytes()).hexdigest() != fingerprint:
                raise RuntimeError("Customized generator model changed after restart")
        print(f"REAL SERVER PASS: {args.edition} / {args.platform} / {args.version}")
        summary = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary:
            with open(summary, "a") as out:
                out.write(f"\n- PASS: {args.edition} / {args.platform} / {args.version}: actual server + two clients + restart (Premium also forced storage crash + recovery).\n")
    except BaseException:
        for log in sorted(root.glob("*.log")):
            print(f"\n--- {log.name} (tail) ---", file=sys.stderr)
            print("\n".join(log.read_text(errors="replace").splitlines()[-180:]), file=sys.stderr)
        raise
    finally:
        if args.license_fixture is not None:
            server, thread, _, _ = args.license_fixture
            server.shutdown()
            server.server_close()
            thread.join(timeout=5)
        # Persistent Docker runners must not accumulate disposable worlds.
        # Never delete a user-specified working directory.
        if args.work_dir is None and not args.keep_work_dir:
            shutil.rmtree(root)


if __name__ == "__main__":
    main()
