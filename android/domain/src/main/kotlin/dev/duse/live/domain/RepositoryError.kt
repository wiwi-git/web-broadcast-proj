package dev.duse.live.domain

/** Repository가 던지는 오류. Controller는 이것만 잡아 사용자 문구를 고른다 (코루틴 취소는 잡지 않는다) */
sealed class RepositoryError(message: String) : Exception(message) {
    /** 서버에 닿지 못했다 (오프라인, 시간 초과) */
    class Unreachable : RepositoryError("unreachable")

    /** 로그인이 필요하거나 세션이 끝났다 (서버 세션은 30분, ADR-0003) */
    class Unauthorized : RepositoryError("unauthorized")

    /** 서버가 오류로 답했다. detail은 서버가 준 사용자용 문구 */
    class Server(val status: Int, val detail: String?) : RepositoryError("server $status")

    /** 응답을 읽지 못했다 */
    class InvalidResponse : RepositoryError("invalid response")

    /** 올릴 파일을 읽지 못했다 (지워졌거나 읽기 권한이 없어졌다) */
    class UnreadableFile : RepositoryError("unreadable file")
}
