import AppKit
import Network

struct Request { let method, path: String; let headers: [String: String]; let body: Data
    /// The Tailscale address it came from, nil when that is this Mac.
    var from: String? }
struct Response { var status = 200, type = "text/plain; charset=utf-8", body = Data()
    static func text(_ s: Int, _ t: String) -> Response { Response(status: s, body: Data(t.utf8)) }
    static func json(_ o: Any) -> Response { Response(type: "application/json", body: (try? JSONSerialization.data(withJSONObject: o)) ?? Data()) }
}

/// A very small web server. It listens on 127.0.0.1, where `tailscale serve` passes on what phones ask for by name, and on this Mac's
/// Tailscale address for those that use the number. It listens there itself because `serve` would hide which phone is calling. Never on any other address.
final class WebServer {
    static let port: UInt16 = seat?.port ?? (isDev ? 8788 : 8787)
    var handler: ((Request, @escaping (Response) -> Void) -> Void)?
    /// Names this server answers to. Anything else is refused, so other web sites cannot reach it through the phone's browser.
    var hosts: Set<String> = ["localhost", "127.0.0.1"]
    private var listener: NWListener?, door: DispatchSourceRead?, doorAt = ""
    private let q = DispatchQueue(label: "web")

    func start(_ failed: @escaping (String) -> Void) {
        let p = NWParameters.tcp
        p.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .init(rawValue: Self.port)!)
        p.allowLocalEndpointReuse = true
        do { listener = try NWListener(using: p) } catch { failed("\(error)"); return }
        listener?.stateUpdateHandler = { if case .failed(let e) = $0 { failed("\(e)") } }
        listener?.newConnectionHandler = { [weak self] c in guard let self else { return }; c.start(queue: q); read(c, Data()) }
        listener?.start(queue: q)
    }
    /// Opens the door at the Tailscale address, again when that changed. Nil closes it.
    /// A plain socket: NWListener says it listens there, but nothing gets through to it.
    func open(at ip: String?) {
        q.async { [self] in
            if let ip, ip == doorAt { return }
            door?.cancel(); door = nil; doorAt = ""
            guard let ip, seat == nil else { return }
            let fd = socket(AF_INET, SOCK_STREAM, 0); guard fd >= 0 else { return }
            var on: Int32 = 1; setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &on, socklen_t(MemoryLayout<Int32>.size))
            var a = sockaddr_in(); a.sin_len = UInt8(MemoryLayout<sockaddr_in>.size); a.sin_family = sa_family_t(AF_INET); a.sin_port = in_port_t(Tailscale.Info.numberPort).bigEndian
            let bound = inet_pton(AF_INET, ip, &a.sin_addr) == 1 && withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { Darwin.bind(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } } == 0
            guard bound, listen(fd, 32) == 0, fcntl(fd, F_SETFL, O_NONBLOCK) == 0 else { log("web: could not listen at \(ip): \(String(cString: strerror(errno)))"); close(fd); return } // tried again soon
            let d = DispatchSource.makeReadSource(fileDescriptor: fd, queue: q)
            d.setEventHandler { [weak self] in self?.answer(fd) }
            d.setCancelHandler { close(fd) }
            door = d; doorAt = ip; d.resume(); log("web: listening at \(ip):\(Tailscale.Info.numberPort)")
        }
    }
    private let callers = DispatchQueue(label: "callers", attributes: .concurrent), room = DispatchSemaphore(value: 24)
    private func answer(_ door: Int32) {
        var a = sockaddr_in(), n = socklen_t(MemoryLayout<sockaddr_in>.size)
        let c = withUnsafeMutablePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { accept(door, $0, &n) } }
        guard c >= 0 else { return }
        var text = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN)); inet_ntop(AF_INET, &a.sin_addr, &text, socklen_t(INET_ADDRSTRLEN))
        let from = String(cString: text)
        // Somebody on the same Wi-Fi could send here too: only addresses Tailscale hands out (100.64.0.0/10) get an answer.
        guard Self.inTailnet(from), room.wait(timeout: .now()) == .success else { close(c); return }
        var wait = timeval(tv_sec: 5, tv_usec: 0), on: Int32 = 1
        for o in [SO_RCVTIMEO, SO_SNDTIMEO] { setsockopt(c, SOL_SOCKET, o, &wait, socklen_t(MemoryLayout<timeval>.size)) }
        setsockopt(c, SOL_SOCKET, SO_NOSIGPIPE, &on, socklen_t(MemoryLayout<Int32>.size)); _ = fcntl(c, F_SETFL, 0)
        callers.async { [self] in
            let end = { [room] in close(c); room.signal() }
            var all = Data(), part = [UInt8](repeating: 0, count: 65536); let until = Date().addingTimeInterval(10)
            while Date() < until, all.count <= 262_144 {
                let n = recv(c, &part, part.count, 0); guard n > 0 else { break }
                all.append(contentsOf: part[..<n])
                guard var r = Self.parse(all) else { continue }
                r.from = from
                route(r) { [callers] answer in callers.async {
                    let out = Self.bytes(answer, r.method == "HEAD"); var at = 0
                    out.withUnsafeBytes { b in while at < b.count { let n = Darwin.send(c, b.baseAddress! + at, b.count - at, 0); if n <= 0 { break }; at += n } }
                    shutdown(c, SHUT_WR); end()
                } }
                return
            }
            end()
        }
    }
    static func inTailnet(_ ip: String) -> Bool { let n = ip.split(separator: ".").compactMap { UInt8($0) }; return n.count == 4 && n[0] == 100 && n[1] & 0xC0 == 64 }
    /// Who `serve` says is calling.
    private static func caller(_ h: [String: String]) -> String? { h["x-forwarded-for"]?.split(separator: ",").last.map { $0.trimmingCharacters(in: .whitespaces) } }

    private func read(_ c: NWConnection, _ got: Data) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] d, _, end, err in
            guard let self else { return }
            var all = got; if let d { all.append(d) }
            if var r = Self.parse(all) { r.from = Self.caller(r.headers); route(r) { self.send($0, r.method == "HEAD", c) } }
            else if end || err != nil || all.count > 262_144 { c.cancel() }
            else { read(c, all) }
        }
    }
    private static func parse(_ d: Data) -> Request? {
        guard let e = d.range(of: Data("\r\n\r\n".utf8)), let head = String(data: d[..<e.lowerBound], encoding: .utf8) else { return nil }
        let lines = head.components(separatedBy: "\r\n"), first = lines[0].split(separator: " ")
        guard first.count >= 2 else { return nil }
        var h: [String: String] = [:]
        for l in lines.dropFirst() { if let i = l.firstIndex(of: ":") { h[l[..<i].lowercased()] = l[l.index(after: i)...].trimmingCharacters(in: .whitespaces) } }
        let n = Int(h["content-length"] ?? "0") ?? 0, body = d[e.upperBound...]
        guard n >= 0, body.count >= n else { return nil }
        return Request(method: String(first[0]), path: String(first[1].split(separator: "?").first ?? "/"), headers: h, body: Data(body.prefix(n)), from: nil)
    }
    private func route(_ r: Request, _ done: @escaping (Response) -> Void) {
        let host = (r.headers["host"] ?? "").lowercased(), name = host.split(separator: ":").first.map(String.init) ?? ""
        guard hosts.contains(name) else { return done(.text(403, "Unknown host")) }
        if let o = r.headers["origin"], URLComponents(string: o)?.host?.lowercased() != name { return done(.text(403, "Wrong origin")) }
        handler?(r, done) ?? done(.text(404, "Not found"))
    }
    private static func bytes(_ r: Response, _ headOnly: Bool) -> Data {
        var out = Data("HTTP/1.1 \(r.status) \(r.status == 200 ? "OK" : "Error")\r\nContent-Type: \(r.type)\r\nContent-Length: \(r.body.count)\r\nCache-Control: no-cache\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n".utf8)
        if !headOnly { out.append(r.body) }
        return out
    }
    private func send(_ r: Response, _ headOnly: Bool, _ c: NWConnection) {
        c.send(content: Self.bytes(r, headOnly), contentContext: .finalMessage, isComplete: true, completion: .contentProcessed { _ in c.cancel() })
    }
}

/// Uses the installed Tailscale: reads this Mac's name and address, and publishes the web server inside the tailnet.
/// `serve` runs under a small guard process (see Guard), so publishing ends when the app does, even in a crash. Never uses `funnel`.
final class Tailscale {
    struct Info { let name, ip, id: String; let https: Bool
        /// For phones that cannot look up the Mac's name. `serve` only answers web requests by name, so the web server listens here itself.
        static let numberPort = isDev ? 8089 : 8081
        var numberURL: String { "http://\(ip):\(Self.numberPort)/" }
        /// Certificates only cover the full name. Without them Chrome refuses the full name over plain HTTP, but accepts the short one.
        var url: String { https && !isDev ? "https://\(name)/" : "http://\(name.split(separator: ".")[0])\(isDev ? ":8080" : "")/" }
    }
    private var children: [[String]: (Process, Pipe)] = [:], wanted: [[String]] = []
    private static let tool = ([ProcessInfo.processInfo.environment["PRIMORDIA_TAILSCALE"]].compactMap { isDev ? $0 : nil } + ["/usr/local/bin/tailscale", "/opt/homebrew/bin/tailscale", "/Applications/Tailscale.app/Contents/MacOS/Tailscale"])
        .first { FileManager.default.isExecutableFile(atPath: $0) }

    private static func process(_ args: [String]) -> Process? {
        guard let tool else { return nil }
        let p = Process(); p.executableURL = URL(fileURLWithPath: tool); p.arguments = args
        p.environment = ProcessInfo.processInfo.environment.merging(["TAILSCALE_BE_CLI": "1"]) { $1 }
        return p
    }
    static func info() -> Info? {
        guard let p = process(["status", "--json"]) else { return nil }
        let out = Pipe(); p.standardOutput = out; p.standardError = FileHandle.nullDevice
        guard (try? p.run()) != nil else { return nil }
        let d = out.fileHandleForReading.readDataToEndOfFile(); p.waitUntilExit()
        guard let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], j["BackendState"] as? String == "Running",
              let s = j["Self"] as? [String: Any], let n = s["DNSName"] as? String,
              let ip = (s["TailscaleIPs"] as? [String])?.first(where: { $0.contains(".") }) else { return nil }
        let certs = j["CertDomains"] as? [String] ?? []
        return Info(name: n.trimmingCharacters(in: ["."]).lowercased(), ip: ip, id: s["ID"] as? String ?? "", https: !certs.isEmpty)
    }
    private static var known: [String: (id: String, device: String, at: Date)] = [:], knownLock = NSLock()
    /// The device at an address: an id that stays the same for as long as it is in the network, and its name. Slow the first time: not for the main queue.
    static func device(at ip: String) -> (id: String, device: String)? {
        knownLock.lock(); let k = known[ip]; knownLock.unlock()
        if let k, Date().timeIntervalSince(k.at) < 60 { return (k.id, k.device) }
        guard ip.range(of: #"^[0-9a-f.:]+$"#, options: .regularExpression) != nil, let p = process(["whois", "--json", ip]) else { return nil }
        let out = Pipe(); p.standardOutput = out; p.standardError = FileHandle.nullDevice
        guard (try? p.run()) != nil else { return nil }
        let d = out.fileHandleForReading.readDataToEndOfFile(); p.waitUntilExit()
        guard let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], let n = j["Node"] as? [String: Any], let id = n["StableID"] as? String, !id.isEmpty else { return nil }
        let name = n["ComputedName"] as? String ?? (n["Name"] as? String)?.split(separator: ".").first.map(String.init) ?? "Phone"
        knownLock.lock(); known[ip] = (id, name, Date()); knownLock.unlock()
        return (id, name)
    }
    func publish(_ i: Info) {
        stop()
        wanted = [[isDev ? "--http=8080" : i.https ? "--https=443" : "--http=80", "http://127.0.0.1:\(WebServer.port)"]]
        keepUp()
    }
    /// Starts what is missing, one at a time: Tailscale refuses two changes at once.
    func keepUp() {
        children = children.filter { $0.value.0.isRunning }
        guard let w = wanted.first(where: { children[$0] == nil }) else { return }
        run(w)
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            guard let self, let next = wanted.first(where: { self.children[$0] == nil }) else { return }
            run(next)
        }
    }
    private func run(_ what: [String]) {
        guard let tool = Self.tool else { return }
        let p = Process(); p.executableURL = Bundle.main.executableURL
        p.arguments = [Guard.flag, "\(getpid())", isDev ? "--dev" : "--normal", tool, "serve"] + what
        let out = Pipe(), open = Pipe(); p.standardOutput = out; p.standardError = out; p.standardInput = open
        out.fileHandleForReading.readabilityHandler = { h in
            let d = h.availableData
            if d.isEmpty { h.readabilityHandler = nil; return }
            for l in String(decoding: d, as: UTF8.self).split(separator: "\n") where !l.hasPrefix("Warning: client version") && !l.hasPrefix("Press") { log("tailscale: \(l)") }
        }
        do { try p.run(); children[what] = (p, open) } catch { log("tailscale: serve did not start (\(error))") }
    }
    func stop() {
        wanted = []
        for c in children.values { try? c.1.fileHandleForWriting.close() }
        for c in children.values where c.0.isRunning { c.0.waitUntilExit() }
        children = [:]
    }
}

/// The app starts a second copy of itself as `--guard <command>`. It runs the command and waits. Its standard input is a pipe
/// held open by the app, so when the app goes away for any reason the pipe closes, and the guard stops the command and
/// restores the brightness.
enum Guard {
    static let flag = "--guard"
    static func run(_ all: [String]) -> Never {
        let owner = pid_t(all[0]) ?? 0, args = Array(all.dropFirst(2))
        for s in [SIGINT, SIGTERM, SIGHUP] { signal(s, SIG_IGN) } // it ends with the app, not before
        let p = Process(); p.executableURL = URL(fileURLWithPath: args[0]); p.arguments = Array(args.dropFirst())
        p.environment = ProcessInfo.processInfo.environment.merging(["TAILSCALE_BE_CLI": "1"]) { $1 }
        p.standardInput = FileHandle.nullDevice
        p.terminationHandler = { _ in exit(0) } // the app notices and starts it again
        do { try p.run() } catch { print("could not start: \(error)"); exit(1) }
        while case let d = FileHandle.standardInput.availableData, !d.isEmpty {}
        p.terminationHandler = nil
        p.terminate()
        // When the app is merely republishing, it is still there and still streaming.
        usleep(300_000)
        if kill(owner, 0) != 0 { Brightness.restore("the app is gone") }
        p.waitUntilExit(); exit(0)
    }
}
