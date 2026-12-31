q="${XDG_RUNTIME_DIR:-/run/user/$(id -u)}/qkit/status.json"
while :; do
n=$(date +%s%N 2>/dev/null)
case "$n" in ''|*[!0-9]*) n=$(( $(date +%s) * 1000000000 ));; esac
echo "t_ms=$((n/1000000))"
echo "now=$((n/1000000000))"
if [ -r "$q" ]; then
  j=$(tr -d '\n\r' < "$q" 2>/dev/null)
  for k in ts cpu_temp gpu_temp cpu_rpm gpu_rpm power_mode battery cooler; do
    v=$(printf '%s' "$j" | sed -n "s/.*\"$k\" *: *\"\{0,1\}\([^,}\"]*\).*/\1/p")
    case "$v" in ''|null|'{'*|'['*) ;; *) echo "qk_$k=$v";; esac
  done
fi
awk '/^cpu /{t=0;for(i=2;i<=NF;i++)t+=$i;print "cpu_total=" t;print "cpu_idle=" ($5+$6)}' /proc/stat 2>/dev/null
[ -r /proc/loadavg ] && echo "load=$(cut -d' ' -f1 /proc/loadavg)"
awk '/^MemTotal:/{print "mem_total=" $2} /^MemAvailable:/{print "mem_avail=" $2}' /proc/meminfo 2>/dev/null
df -P / 2>/dev/null | awk 'NR==2{print "disk_total=" $2;print "disk_used=" $3}'
awk '$3 ~ /^(sd[a-z]+|vd[a-z]+|xvd[a-z]+|hd[a-z]+|nvme[0-9]+n[0-9]+|mmcblk[0-9]+)$/{r+=$6;w+=$10;m=1} END{if(m){print "disk_rd=" (r+0);print "disk_wr=" (w+0)}}' /proc/diskstats 2>/dev/null
awk -F'[: ]+' 'NR>2 && $2!="lo"{rx+=$3;tx+=$11;m=1} END{if(m){print "net_rx=" (rx+0);print "net_tx=" (tx+0)}}' /proc/net/dev 2>/dev/null
t=""
for z in /sys/class/thermal/thermal_zone*; do
  [ -r "$z/temp" ] || continue
  ty=$(cat "$z/type" 2>/dev/null)
  v=$(cat "$z/temp" 2>/dev/null)
  case "$ty" in *cpu*|*CPU*|*pkg*|*soc*|*core*|*k10*) t=$v; break;; esac
  [ -z "$t" ] && t=$v
done
if [ -z "$t" ]; then
  for h in /sys/class/hwmon/hwmon*; do
    v=$(cat "$h/temp1_input" 2>/dev/null)
    [ -n "$v" ] && { t=$v; break; }
  done
fi
case "$t" in ''|*[!0-9-]*) ;; *) echo "cpu_temp=$((t/1000))";; esac
ps -eo pcpu=,comm= --sort=-pcpu 2>/dev/null | head -5 | sed 's/^ *//; s/^/top=/'
echo end=1
[ -n "$SYSINFO_ONCE" ] && exit 0
sleep 3
done
