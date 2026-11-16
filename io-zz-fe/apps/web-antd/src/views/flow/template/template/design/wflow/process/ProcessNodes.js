/**
 * 需要创建新的节点，统一在本js内进行配置
 */
import {getRandNodeId} from "../utils/ProcessUtil.js";
import {defineAsyncComponent} from "vue";

const Nodes = import.meta.glob('./node/*.vue')
const NodeConfigs = import.meta.glob('./config/*.vue')

//批量导出所有的component下面的表单组件
export const NodeComponents = {}
Object.keys(Nodes).forEach((key) => {
  const name = key.replace(/^.+\/([^/]+)\.vue$/, '$1')
  NodeComponents[name] = defineAsyncComponent(Nodes[key])
})

export const NodeComponentConfigs = {}
Object.keys(NodeConfigs).forEach((key) => {
  const name = key.replace(/^.+\/([^/]+)\.vue$/, '$1')
  NodeComponentConfigs[name] = defineAsyncComponent(NodeConfigs[key])
})

const createGateway = (type) => {
  return {
    id: getRandNodeId() + '_fork',
    type: 'Gateway',
    name: '网关节点',
    parentId: null,
    childId: null,
    props: {
      type: type,
      branch: [
        //默认创建俩分支
        branchNode[type].createSelf(1),
        branchNode[type].createSelf()
      ]
    },
    branch: [[], []] //默认要创建2个空分支
  }
}

//定义分支子节点
const branchNode = {
  Exclusive: {
    name: '互斥条件',
    icon: 'Share',
    color: '#10b981',
    //创建自身
    createSelf(i) {
      return {
        id: getRandNodeId(),
        type: 'Exclusive',
        name: i ? '条件' + i : '默认条件',
        parentId: null,
        childId: null,
        props: {
          logic: true, //组关系
          groups: [ //组条件
            {
              logic: true, //组内条件关系
              conditions: []
            }
          ]
        },
      }
    },
    create() {
      return createGateway('Exclusive')
    }
  },
  Parallel: {
    name: '并行分支',
    icon: 'Operation',
    color: '#6366f1',
    //创建自身
    createSelf(i) {
      return {
        id: getRandNodeId(),
        type: 'Parallel',
        name: '并行路径' + (i ? i: 2),
        parentId: null,
        childId: null,
        props: {},
      }
    },
    create() {
      return createGateway('Parallel')
    }
  },
}

//开始节点
const Start = {
  create() {
    return {
      id: 'node_root',
      type: 'Start',
      name: '发起人',
      parentId: null,
      childId: null,
      props: {},
    }
  }
}
//审批节点
const Approval = {
  name: '审批人',
  icon: 'Stamp',
  color: '#f59e0b',
  create() {
    return {
      id: getRandNodeId(),
      type: 'Approval',
      name: '审批人',
      parentId: null,
      childId: null,
      props: {
        mode: 'USER', //审批方式：人工处理、自动通过、自动拒绝
        ruleType: 'ASSIGN_USER', //规则类型，用哪种审批规则
        taskMode: { //审批模式：默认或签（会签为全部同意，任一驳回即终止）
          type: 'OR',
        },
        needSign: false,
        assignUser: [], //指定人员
        rootSelect: {
          multiple: false, //是否多选
        },
        leader: { //部门负责人
          level: 1,
          emptySkip: false
        },
        leaderTop: {
          level: 0, //级数
          toEnd: false, //直到终点还是指定级别数
          emptySkip: false
        },
        assignDept: {
          dept: [], //指定的部门
          type: 'LEADER' //部门主管
        },
        assignRole: [],
        assignGroup: [], //工作组（flow 模块自维护的用户组）
        noUserHandler: { //无人时的处理规则
          type: 'TO_NEXT',
          assigned: []
        },
        sameRoot: {
          type: 'TO_SELF',
          assigned: []
        },
        timeout: { //超时处理
          enable: false,
          time: 1,
          timeUnit: 'M',
          type: 'TO_PASS', //自动通过
        }
      },
    }
  }
}

//抄送节点
const Cc = {
  name: '抄送人',
  icon: 'Promotion',
  color: '#3b82f6',
  create() {
    return {
      id: getRandNodeId(),
      type: 'Cc',
      name: '抄送人',
      parentId: null,
      childId: null,
      props: {
        ruleType: 'ASSIGN_USER', //规则类型，用哪种抄送规则
        assignUser: [], //指定人员
        rootSelect: {
          multiple: false, //是否多选
        },
        assignDept: {
          dept: [], //指定的部门
          type: 'LEADER' //部门主管
        },
        assignRole: [],
      },
    }
  }
}


//办理人节点：与审批人同样的人工任务，额外允许按字段配置表单权限（只读/可编辑/必填/隐藏）
const Handler = {
  name: '办理人',
  icon: 'Edit',
  color: '#ec4899',
  create() {
    const node = Approval.create()
    node.name = '办理人'
    node.props.isHandler = true
    node.props.fieldPermissions = {} //字段编码 → READONLY/EDIT/REQUIRED/HIDDEN（缺省只读）
    return node
  }
}

//延迟节点：固定时长（分钟/小时/天）/ 固定时间（到点后自动流转）
const Delay = {
  name: '延迟器',
  icon: 'Clock',
  color: '#0ea5e9',
  create() {
    return {
      id: getRandNodeId(),
      type: 'Delay',
      name: '延迟器',
      parentId: null,
      childId: null,
      props: {
        mode: 'DURATION', //DURATION 固定时长 / DATETIME 固定时间
        duration: 1, //固定时长数值
        timeUnit: 'H', //时长单位：M 分钟、H 小时、D 天
        dateTime: '', //固定时间（yyyy-MM-ddTHH:mm:ss）
      },
    }
  }
}


export default {
  //审批节点
  Approval: Approval,
  Cc: Cc,
  //办理人节点（人工任务 + 表单字段权限）
  Handler: Handler,
  Start: Start,
  //注入分支节点定义
  ...branchNode,
  //延迟节点（放在最后，保持插入面板原有 2x2 布局）
  Delay: Delay,
}


