### 分页
POST {{host}}/xxx/page
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
  "page": 1,
  "pageSize": 10,
  "sort": ["id__DESC"]
}

### 列表
POST {{host}}/xxx/list
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
}

### 详情
POST {{host}}/xxx/detail
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
  "id": 1
}

### 新增
POST {{host}}/xxx/upsert
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
  "sValue": "Xxx999",
  "items": [
    {
      "itemValue": "item"
    }
  ],
  "operator": {
    "operatorId": 1,
    "operatorName": "Xxx",
    "operatorOrgId": 1,
    "operatorOrgName": "Xxx"
  }
}

### 更新
POST {{host}}/xxx/upsert
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
  "id": 1,
  "sValue": "Xxx",
  "operator": {
    "operatorId": 1,
    "operatorName": "Xxx",
    "operatorOrgId": 1,
    "operatorOrgName": "Xxx"
  }
}

### 统计（按 status 分组统计 id 数量与 sValue 汇总）
POST {{host}}/xxx/stat
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
  "stat": {
    "items": [
      {"statType": "COUNT", "field": "id", "distinct": true},
      {"statType": "SUM", "field": "sValue", "alias": "total"}
    ],
    "groupByFields": ["status"],
    "limit": 200
  }
}

### 下拉选项
POST {{host}}/xxx/web-options
Accept: application/json
Content-Type: application/json
Authorization: Raw {}

{
}
