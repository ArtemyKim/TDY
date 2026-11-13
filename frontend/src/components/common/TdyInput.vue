<!-- 입력 필드 — 프로토타입 .field + .inp: 높이 52, radius 12, 1.5px line, focus primary, .err 빨강 (NFR-04) -->
<script setup>
defineProps({
  modelValue: { type: [String, Number], default: '' },
  label: { type: String, default: '' },
  id: { type: String, default: undefined },
  type: { type: String, default: 'text' },
  placeholder: { type: String, default: '' },
  error: { type: [Boolean, String], default: false }, // true 또는 오류 문구
  inputStyle: { type: String, default: '' },
  autocomplete: { type: String, default: 'off' },
  inputmode: { type: String, default: undefined },
  disabled: { type: Boolean, default: false },
})
defineEmits(['update:modelValue', 'blur'])
</script>

<template>
  <div class="field">
    <label v-if="label" :for="id"><slot name="label">{{ label }}</slot></label>
    <input
      :id="id"
      class="inp"
      :class="{ err: !!error }"
      :type="type"
      :value="modelValue"
      :placeholder="placeholder"
      :autocomplete="autocomplete"
      :inputmode="inputmode"
      :disabled="disabled"
      :style="inputStyle"
      @input="$emit('update:modelValue', $event.target.value)"
      @blur="$emit('blur')"
    />
    <slot />
    <span v-if="typeof error === 'string' && error" class="errnote">{{ error }}</span>
  </div>
</template>
