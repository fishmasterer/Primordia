package link

import "tailscale.com/net/netmon"

func defaultInterface(name string) { netmon.UpdateLastKnownDefaultRouteInterface(name) }
