//go:build android

package androiddns

import (
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

var (
	proxyOnce sync.Once
	proxyAddr string
)

// LocalDNSProxyAddr starts a lightweight loopback HTTP/CONNECT proxy backed by Go's
// androiddns resolver so native binaries without /etc/resolv.conf can reach the internet.
func LocalDNSProxyAddr() string {
	proxyOnce.Do(func() {
		ln, err := net.Listen("tcp", "127.0.0.1:0")
		if err != nil {
			return
		}
		proxyAddr = "http://" + ln.Addr().String()
		transport := &http.Transport{
			DialContext: (&net.Dialer{Timeout: 15 * time.Second}).DialContext,
		}
		srv := &http.Server{
			Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				if r.Method == http.MethodConnect {
					dst, err := net.DialTimeout("tcp", r.Host, 15*time.Second)
					if err != nil {
						http.Error(w, err.Error(), http.StatusBadGateway)
						return
					}
					hj, ok := w.(http.Hijacker)
					if !ok {
						dst.Close()
						http.Error(w, "hijack unsupported", http.StatusInternalServerError)
						return
					}
					client, _, err := hj.Hijack()
					if err != nil {
						dst.Close()
						return
					}
					_, _ = client.Write([]byte("HTTP/1.1 200 Connection Established\r\n\r\n"))
					go func() {
						defer dst.Close()
						defer client.Close()
						_, _ = io.Copy(dst, client)
					}()
					go func() {
						defer dst.Close()
						defer client.Close()
						_, _ = io.Copy(client, dst)
					}()
					return
				}
				outReq := r.Clone(r.Context())
				outReq.RequestURI = ""
				if outReq.URL.Scheme == "" {
					outReq.URL.Scheme = "http"
				}
				if outReq.URL.Host == "" {
					outReq.URL.Host = r.Host
				}
				resp, err := transport.RoundTrip(outReq)
				if err != nil {
					http.Error(w, err.Error(), http.StatusBadGateway)
					return
				}
				defer resp.Body.Close()
				for k, vv := range resp.Header {
					if strings.EqualFold(k, "Proxy-Connection") {
						continue
					}
					for _, v := range vv {
						w.Header().Add(k, v)
					}
				}
				w.WriteHeader(resp.StatusCode)
				_, _ = io.Copy(w, resp.Body)
			}),
		}
		go func() { _ = srv.Serve(ln) }()
	})
	return proxyAddr
}
