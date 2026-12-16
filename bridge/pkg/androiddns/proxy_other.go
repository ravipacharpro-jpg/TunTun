//go:build !android

package androiddns

func LocalDNSProxyAddr() string {
	return ""
}
