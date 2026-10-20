/**
 * Flowable 属性面板提供者
 * @description 为 bpmn-js-properties-panel 追加 Flowable 扩展分组：
 * - 用户任务：assignee / candidateUsers / candidateGroups / formKey / dueDate / priority
 * - 开始事件：formKey
 * 属性来源于 flowable.json moddle 描述符（序列化为 flowable:xxx 属性）
 */
import { is } from 'bpmn-js/lib/util/ModelUtil';
import { isTextFieldEntryEdited, TextFieldEntry } from '@bpmn-io/properties-panel';
import { useService } from 'bpmn-js-properties-panel';

/** translate 服务类型 */
type Translate = (
  key: string,
  replacements?: Record<string, string>,
) => string;

/** 属性面板注册接口 */
interface PropertiesPanel {
  registerProvider: (provider: unknown) => void;
}

/** 属性分组 */
interface PropertiesGroup {
  entries: {
    component: unknown;
    id: string;
    isEdited: (
      entry?: unknown,
      value?: unknown,
      previousValue?: unknown,
    ) => boolean;
  }[];
  id: string;
  label: string;
}

/** 创建通用文本属性条目（读 businessObject 属性，写 modeling.updateProperties） */
function createTextFieldEntry(options: {
  element: any;
  id: string;
  label: string;
  property: string;
}) {
  const { element, id, label, property } = options;

  return function TextFieldEntryComponent() {
    const modeling = useService<any>('modeling');
    const debounce = useService<(fn: () => void) => () => void>('debounceInput');
    const translate = useService<Translate>('translate');

    return TextFieldEntry({
      debounce,
      element,
      getValue: () => element.businessObject?.[property] ?? '',
      id,
      label: translate(label),
      setValue: (value) => modeling.updateProperties(element, { [property]: value }),
    });
  };
}

function createFlowableUserTaskGroup(
  element: any,
  translate: Translate,
): PropertiesGroup {
  const group: PropertiesGroup = {
    entries: [],
    id: 'flowable',
    label: translate('Flowable Configuration'),
  };

  const fields: { id: string; label: string; property: string }[] = [
    { id: 'assignee', label: 'Assignee', property: 'assignee' },
    { id: 'candidateUsers', label: 'Candidate Users', property: 'candidateUsers' },
    {
      id: 'candidateGroups',
      label: 'Candidate Groups',
      property: 'candidateGroups',
    },
    { id: 'formKey', label: 'Form Key', property: 'formKey' },
    { id: 'dueDate', label: 'Due Date', property: 'dueDate' },
    { id: 'priority', label: 'Priority', property: 'priority' },
  ];

  fields.forEach(({ id, label, property }) => {
    group.entries.push({
      component: createTextFieldEntry({ element, id, label, property }),
      id,
      isEdited: isTextFieldEntryEdited,
    });
  });

  return group;
}

function createFlowableStartEventGroup(
  element: any,
  translate: Translate,
): PropertiesGroup {
  return {
    entries: [
      {
        component: createTextFieldEntry({
          element,
          id: 'startFormKey',
          label: 'Form Key',
          property: 'formKey',
        }),
        id: 'startFormKey',
        isEdited: isTextFieldEntryEdited,
      },
    ],
    id: 'flowable-start',
    label: translate('Flowable Configuration'),
  };
}

export default class FlowablePropertiesProvider {
  static $inject = ['propertiesPanel', 'translate'];

  constructor(
    propertiesPanel: PropertiesPanel,
    private translate: Translate,
  ) {
    propertiesPanel.registerProvider(this);
  }

  getGroups(element: any) {
    return (groups: PropertiesGroup[]) => {
      if (is(element, 'bpmn:UserTask')) {
        groups.push(createFlowableUserTaskGroup(element, this.translate));
      }
      if (is(element, 'bpmn:StartEvent')) {
        groups.push(createFlowableStartEventGroup(element, this.translate));
      }
      return groups;
    };
  }
}
