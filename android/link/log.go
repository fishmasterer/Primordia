package link

import (
	"fmt"
	"regexp"
)

var keys = regexp.MustCompile(`tskey-[A-Za-z0-9-]+`)

// logTo writes the network's log to the phone's, never with an invite's key in it.
func logTo(p Phone) func(string, ...any) {
	return func(format string, args ...any) {
		p.Log(keys.ReplaceAllString(fmt.Sprintf(format, args...), "tskey-…"))
	}
}
