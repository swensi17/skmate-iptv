//! Почему канал не открылся. mpv отвечает одним «loading failed», причина остаётся в его журнале.
//! Слова здесь те, которые страница разбирает в понятную надпись (`packages/player/src/diagnose.ts` ветки `lg-tizen`).

/// `said`: что сказал сам mpv, `log`: его журнал с начала открытия. Адресов в ответе нет.
pub fn why(said: &str, log: &[String]) -> String {
    log.iter().rev().find_map(|l| status(l)).or_else(|| log.iter().rev().find_map(|l| known(l))).unwrap_or_else(|| said.to_owned())
}

fn status(line: &str) -> Option<String> {
    let line = line.to_lowercase();
    let code = line.split_once("http error ")?.1.get(..3)?;
    code.parse::<u16>().is_ok().then(|| format!("http error {code}"))
}

fn known(line: &str) -> Option<String> {
    let l = line.to_lowercase();
    let any = |words: &[&str]| words.iter().any(|w| l.contains(w));
    let found = if any(&["failed to resolve", "name or service not known", "no such host", "could not resolve"]) {
        "network timeout: server not found"
    } else if any(&["certificate"]) {
        "certificate verify failed"
    } else if any(&["timed out", "timeout was reached", "error number -138 "]) {
        "network timeout"
    } else if any(&["connection refused", "connection reset", "network is unreachable", "no route to host"])
        || any(&["could not connect", "server returned nothing", "failure when receiving"])
        || l.contains("connection ") && l.contains(" failed")
    {
        "connection refused"
    } else if any(&["invalid data found", "unrecognized file format"]) {
        "unrecognized file format"
    } else {
        return None;
    };
    Some(found.into())
}

#[cfg(test)]
mod tests {
    use super::why;

    fn of(lines: &[&str]) -> String {
        why("loading failed", &lines.iter().map(|l| (*l).to_owned()).collect::<Vec<_>>())
    }

    #[test]
    fn the_reason_comes_from_the_log() {
        assert_eq!(of(&["ffmpeg: http: HTTP error 404 Not Found", "stream: Failed to open http://a/b."]), "http error 404");
        assert_eq!(of(&["ffmpeg: tcp: Connection to tcp://127.0.0.1:1 failed: Connection refused"]), "connection refused");
        assert_eq!(of(&["ffmpeg: tcp: Connection to tcp://10.0.0.1:80 failed: Error number -138 occurred"]), "network timeout");
        assert_eq!(of(&["ffmpeg: tcp: Failed to resolve hostname tv.example: Name or service not known"]), "network timeout: server not found");
        // В сборке для Windows по сети ходит curl, слова у него свои.
        assert_eq!(of(&["curl: error: Could not connect to server", "stream: Failed to open http://a/b."]), "connection refused");
        assert_eq!(of(&["curl: HTTP error 404"]), "http error 404");
        assert_eq!(of(&["curl: error: Timeout was reached"]), "network timeout");
        assert_eq!(of(&["curl: error: Could not resolve hostname"]), "network timeout: server not found");
        assert_eq!(of(&["ffmpeg/demuxer: something else"]), "loading failed");
        assert_eq!(of(&["http error"]), "loading failed");
    }

    #[test]
    fn a_status_outweighs_what_follows_from_it() {
        assert_eq!(of(&["http: HTTP error 403 Forbidden", "hls: Invalid data found when processing input"]), "http error 403");
    }
}
