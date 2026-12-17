$ErrorActionPreference = 'Stop'
$target=Join-Path $PSScriptRoot "../../build/asr24/wav"
New-Item -ItemType Directory -Force -Path $target | Out-Null
Set-Location -LiteralPath $target
New-Item -ItemType Directory -Force -Path raw | Out-Null
$voice=New-Object -ComObject SAPI.SpVoice
$voice.Voice=($voice.GetVoices("Language=804")).Item(0)
if($voice.Voice.GetAttribute("Language") -ne "804"){throw "Not Mandarin"}
$voice.Voice.GetDescription()
$voice.Volume=100
$cases = [ordered]@{
 "01_wechat"="打开微信"
 "02_bluetooth"="打开蓝牙设置"
 "03_apps"="打开应用列表"
 "04_amap"="用高德地图搜索西湖博物馆"
 "05_parcel"="明天下午三点提醒我去取快递"
 "06_taobao"="帮我打开淘宝"
 "07_calculator"="打开计算器"
 "08_gallery"="打开相册"
 "09_hangzhou"="查一下明天杭州的天气"
 "10_meeting"="今天晚上七点在图书馆门口见"
 "11_files"="打开文件管理器"
 "12_alipay"="打开支付宝"
 "13_wifi"="打开 WiFi 设置"
 "14_wps"="打开 WPS"
 "15_qq"="打开 QQ"
}
$lines = foreach($case in $cases.GetEnumerator()){
 $rates = if ($case.Key -match '^0[1-5]_') { @(0,2,-2) } else { @(0) }
 foreach($rate in $rates) {
  $suffix=if($rate -gt 0){"_fast"}elseif($rate -lt 0){"_slow"}else{""}
  $name=$case.Key+$suffix+".wav"
  $voice.Rate=$rate
  $stream=New-Object -ComObject SAPI.SpFileStream
  $stream.Format.Type=18
  $stream.Open("$target\raw\$name",3,$false)
  try {
    $voice.AudioOutputStream=$stream
    $null=$voice.Speak($case.Value,0)
  } finally { $stream.Close() }
  "$name`t$($case.Value)"
 }
}
[IO.File]::WriteAllLines("$target\raw\prompts.tsv", [string[]]$lines, [Text.UTF8Encoding]::new($false))
python (Join-Path $PSScriptRoot "format.py")

