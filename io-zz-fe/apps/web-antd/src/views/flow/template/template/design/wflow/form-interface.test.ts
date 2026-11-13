import { describe, expect, it } from 'vitest';

import { _formFields, setFormRules } from './form-interface';

describe('form-interface', () => {
  it('单选/下拉字段进入条件字段列表，并带出候选项', () => {
    setFormRules([
      { field: 'name', title: '名称', type: 'input' },
      {
        field: 'kind',
        title: '单选框',
        type: 'radio',
        options: [
          { label: '甲', value: 'A' },
          { label: '乙', value: 'B' },
        ],
      },
      { field: 'price', title: '价格', type: 'amount' },
    ]);

    const fields = _formFields.value;
    expect(fields.map((f) => f.key)).toEqual(['name', 'kind', 'price']);

    const kind = fields.find((f) => f.key === 'kind');
    expect(kind?.type).toBe('SelectInput');
    expect(kind?.props.options).toEqual([
      { label: '甲', value: 'A' },
      { label: '乙', value: 'B' },
    ]);
    // 文本/金额分别为文本与数字比较
    expect(fields[0]?.type).toBe('TextInput');
    expect(fields[2]?.type).toBe('NumberInput');
  });

  it('下拉字段同样按单选处理', () => {
    setFormRules([
      {
        field: 'level',
        title: '级别',
        type: 'select',
        options: [{ label: '高', value: 1 }],
      },
    ]);

    expect(_formFields.value[0]?.type).toBe('SelectInput');
  });
});
