#!/usr/bin/env bash
# 在隔离目录中模拟断网、进程重启和重复回执。所有金额、身份和支付结果均为演示数据。
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
if [[ ! -f "$root/target/classes/com/canteen/pos/App.class" || ! -d "$root/target/lib" ]]; then
  echo "请先构建：mvn package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib" >&2
  exit 1
fi
demo=$(mktemp -d)
trap 'rm -rf -- "$demo"' EXIT
mkdir -p "$demo/data"
cp "$root/data/products.json" "$demo/data/"
cd "$demo"
pos() { java -Dfile.encoding=UTF-8 -cp "$root/target/classes:$root/target/lib/*" com.canteen.pos.App; }
check() {
  if ! grep -Eq "$2" "$1"; then
    cat "$1" >&2
    echo "缺少预期输出 $2" >&2
    exit 1
  fi
}
summary() { grep -E '^(订单总数|已确认金额|确认成交|离线待同步|已取消|同步队列)' "$1"; }

# 先取消一笔 4 元的订单，再断网受理一笔 8 元的订单。
sed 's/^network.online.*/network.online = false/' "$root/config.properties" > config.properties
printf 'cashier01\n123456\n1\nP0002\n1\nc\n1\nP0001\n1\nq\n1\n9900000000001\n7\n\n0\n' | pos > offline.log
echo '断网受理后'
summary offline.log
check offline.log '^已确认金额[^0-9]*0\.00 元'
check offline.log '^已取消[^0-9]*1 单'
check offline.log '^同步队列[^0-9]*1 条'

# 重新启动，平台模拟返回“已处理”，再次同步不会产生第二笔收入。
sed -e 's/^network.online.*/network.online = true/' \
    -e 's/^sync.mock.mode.*/sync.mock.mode = DUPLICATE/' "$root/config.properties" > config.properties
printf 'sysadmin\n123456\n6\ns\ns\nb\n7\n\n0\n' | pos > recovered.log
echo '恢复网络后'
summary recovered.log
check recovered.log '^订单总数[^0-9]*2 单'
check recovered.log '^已确认金额[^0-9]*8\.00 元'
check recovered.log '^确认成交[^0-9]*1 单'
check recovered.log '^已取消[^0-9]*1 单'
check recovered.log '^同步队列[^0-9]*0 条'
echo '检查通过。取消单未计入金额，离线单只确认一次。'
