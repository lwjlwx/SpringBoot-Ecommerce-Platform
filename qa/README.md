# 浏览器验收

先启动独立演示数据库的本项目服务，然后在此目录运行 `npm install`、`npm test`、`npm run test:operations`。需要本机已安装 Microsoft Edge；脚本以无界面临时会话运行，不使用个人浏览器数据。用 QA_BASE 环境变量可改变地址，默认 http://127.0.0.1:8080。

测试会创建账号、商品、优惠券、地址和订单，消耗/恢复演示库存，故应在一次性测试库运行，不能对正式数据运行。请在干净种子数据上执行；无需调用真实支付。结果和截图写入 docs/test-evidence 与 docs/screenshots。
