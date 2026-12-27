require_success() {
    local result failed=0
    for result; do
        if [[ ${result#*=} != success ]]; then
            echo "Required job ${result%=*} ended with: ${result#*=}" >&2
            failed=1
        fi
    done
    return "$failed"
}
