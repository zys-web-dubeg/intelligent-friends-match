<!-- src/components/UserProfileEditor.vue -->
<template>
  <div class="user-profile-editor">
    <!-- 弹窗模式 -->
    <el-dialog
        v-if="isModal"
        :title="'编辑伙伴画像'"
        :model-value="visible"
        @update:model-value="handleUpdateVisible"
        width="min(600px, 94vw)"
        :close-on-click-modal="false"
        class="profile-modal"
        append-to-body
    >
      <ProfileCompleteness :profile="profileForm" :user="currentUser" :editable="false" preview
        :loading="loading" :error="loadError" @retry="loadProfile" class="editor-completeness" />
      <el-form
          :model="profileForm"
          :rules="rules"
          :disabled="loading || !!loadError"
          ref="formRef"
          label-width="120px"
      >


        <!-- 头像上传 -->
        <el-form-item label="用户头像" prop="avatar">
          <div class="avatar-upload">
            <el-upload
                class="avatar-uploader"
                action="#"
                :http-request="customUploadAvatar"
                :show-file-list="false"
                accept="image/*"
            >
              <div v-if="profileForm.avatar" class="avatar-preview">
                <img :src="profileForm.avatar" class="avatar" alt="avatar" />
              </div>
              <div v-else class="avatar-placeholder">
                <i class="el-icon-plus avatar-uploader-icon"></i>
                <span class="upload-text">点击上传头像</span>
              </div>
            </el-upload>
            <p class="avatar-tip">支持 JPG、PNG 格式，大小不超过 2MB</p>
          </div>
        </el-form-item>

        <el-form-item label="个人介绍" prop="introduction">
          <div class="introduction-field">
            <el-input
                v-model="profileForm.introduction"
                type="textarea"
                :rows="4"
                :maxlength="500"
                :disabled="saving"
                show-word-limit
                placeholder="介绍一下自己，让伙伴更了解您（最多500字）"
            />
            <div class="introduction-actions">
              <el-button type="primary" plain :disabled="saving" @click="openIntroductionAssist">
                AI 生成介绍
              </el-button>
              <span class="introduction-tip">先预览再应用，应用后仍需点击「保存画像」。</span>
            </div>
          </div>
        </el-form-item>

        <!-- MBTI类型选择 -->
        <el-form-item label="MBTI类型" prop="mbtiType">
          <el-select
              v-model="profileForm.mbtiType"
              placeholder="请选择您的MBTI类型"
              style="width: 100%;"
          >
            <el-option-group label="外向(E) / 内向(I)">
              <el-option label="ESTJ" value="ESTJ" />
              <el-option label="ESTP" value="ESTP" />
              <el-option label="ESFJ" value="ESFJ" />
              <el-option label="ESFP" value="ESFP" />
              <el-option label="ENTJ" value="ENTJ" />
              <el-option label="ENTP" value="ENTP" />
              <el-option label="ENFJ" value="ENFJ" />
              <el-option label="ENFP" value="ENFP" />
              <el-option label="ISTJ" value="ISTJ" />
              <el-option label="ISTP" value="ISTP" />
              <el-option label="ISFJ" value="ISFJ" />
              <el-option label="ISFP" value="ISFP" />
              <el-option label="INTJ" value="INTJ" />
              <el-option label="INTP" value="INTP" />
              <el-option label="INFJ" value="INFJ" />
              <el-option label="INFP" value="INFP" />
            </el-option-group>
          </el-select>
        </el-form-item>

        <!-- 标签编辑 -->
        <el-form-item label="个人标签" prop="tags">
          <el-input
              v-model="profileForm.tags"
              type="textarea"
              :rows="3"
              placeholder="请输入个人标签，用逗号分隔，例如：程序员,前端开发,React"
          />
        </el-form-item>

        <!-- 兴趣爱好 -->
        <el-form-item label="兴趣爱好" prop="interests">
          <el-input
              v-model="profileForm.interests"
              type="textarea"
              :rows="2"
              placeholder="请输入您的兴趣爱好，例如：编程、阅读、音乐、旅行"
          />
        </el-form-item>

        <!-- 偏好设置 -->
        <el-form-item label="偏好设置" prop="preferences">
          <el-input
              v-model="profileForm.preferences"
              type="textarea"
              :rows="2"
              placeholder="请输入您的偏好设置，例如：喜欢安静的工作环境，偏爱敏捷开发"
          />
        </el-form-item>

        <!-- 性格特征 -->
        <el-form-item label="性格特征" prop="personalityTraits">
          <el-input
              v-model="profileForm.personalityTraits"
              type="textarea"
              :rows="2"
              placeholder="请输入您的性格特征，例如：外向、细心、有责任心"
          />
        </el-form-item>

        <!-- 沟通风格 -->
        <el-form-item label="沟通风格" prop="communicationStyle">
          <el-input
              v-model="profileForm.communicationStyle"
              type="textarea"
              :rows="2"
              placeholder="请输入您的沟通风格，例如：直接、友好、注重细节"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="handleCancel">取消</el-button>
        <el-button type="primary" @click="submitProfile" :loading="saving" :disabled="loading || !!loadError">
          <span v-if="!saving">保存画像</span>
          <span v-else>保存中...</span>
        </el-button>
      </template>
    </el-dialog>

    <!-- 内嵌模式（用于兼容旧代码） -->
    <div v-else class="editor-content">
      <ProfileCompleteness :profile="profileForm" :user="currentUser" :editable="false" preview
        :loading="loading" :error="loadError" @retry="loadProfile" class="editor-completeness" />
      <el-form
          :model="profileForm"
          :rules="rules"
          :disabled="loading || !!loadError"
          ref="formRef"
          label-width="120px"
          style="max-width: 600px;"
      >
        <!-- 头像上传 -->
        <el-form-item label="用户头像" prop="avatar">
          <div class="avatar-upload">
            <el-upload
                class="avatar-uploader"
                action="#"
                :http-request="customUploadAvatar"
                :show-file-list="false"
                accept="image/*"
            >
              <div v-if="profileForm.avatar" class="avatar-preview">
                <img :src="profileForm.avatar" class="avatar" alt="avatar" />
              </div>
              <div v-else class="avatar-placeholder">
                <i class="el-icon-plus avatar-uploader-icon"></i>
                <span class="upload-text">点击上传头像</span>
              </div>
            </el-upload>
            <p class="avatar-tip">支持 JPG、PNG 格式，大小不超过 2MB</p>
          </div>
        </el-form-item>

        <el-form-item label="个人介绍" prop="introduction">
          <div class="introduction-field">
            <el-input
                v-model="profileForm.introduction"
                type="textarea"
                :rows="4"
                :maxlength="500"
                :disabled="saving"
                show-word-limit
                placeholder="介绍一下自己，让伙伴更了解您（最多500字）"
            />
            <div class="introduction-actions">
              <el-button type="primary" plain :disabled="saving" @click="openIntroductionAssist">
                AI 生成介绍
              </el-button>
              <span class="introduction-tip">先预览再应用，应用后仍需点击「保存画像」。</span>
            </div>
          </div>
        </el-form-item>

        <!-- MBTI类型选择 -->
        <el-form-item label="MBTI类型" prop="mbtiType">
          <el-select
              v-model="profileForm.mbtiType"
              placeholder="请选择您的MBTI类型"
              style="width: 100%;"
          >
            <el-option-group label="外向(E) / 内向(I)">
              <el-option label="ESTJ" value="ESTJ" />
              <el-option label="ESTP" value="ESTP" />
              <el-option label="ESFJ" value="ESFJ" />
              <el-option label="ESFP" value="ESFP" />
              <el-option label="ENTJ" value="ENTJ" />
              <el-option label="ENTP" value="ENTP" />
              <el-option label="ENFJ" value="ENFJ" />
              <el-option label="ENFP" value="ENFP" />
              <el-option label="ISTJ" value="ISTJ" />
              <el-option label="ISTP" value="ISTP" />
              <el-option label="ISFJ" value="ISFJ" />
              <el-option label="ISFP" value="ISFP" />
              <el-option label="INTJ" value="INTJ" />
              <el-option label="INTP" value="INTP" />
              <el-option label="INFJ" value="INFJ" />
              <el-option label="INFP" value="INFP" />
            </el-option-group>
          </el-select>
        </el-form-item>

        <!-- 标签编辑 -->
        <el-form-item label="个人标签" prop="tags">
          <el-input
              v-model="profileForm.tags"
              type="textarea"
              :rows="3"
              placeholder="请输入个人标签，用逗号分隔"
          />
        </el-form-item>

        <!-- 兴趣爱好 -->
        <el-form-item label="兴趣爱好" prop="interests">
          <el-input
              v-model="profileForm.interests"
              type="textarea"
              :rows="2"
              placeholder="请输入您的兴趣爱好"
          />
        </el-form-item>

        <!-- 偏好设置 -->
        <el-form-item label="偏好设置" prop="preferences">
          <el-input
              v-model="profileForm.preferences"
              type="textarea"
              :rows="2"
              placeholder="请输入您的偏好设置"
          />
        </el-form-item>

        <!-- 性格特征 -->
        <el-form-item label="性格特征" prop="personalityTraits">
          <el-input
              v-model="profileForm.personalityTraits"
              type="textarea"
              :rows="2"
              placeholder="请输入您的性格特征"
          />
        </el-form-item>

        <!-- 沟通风格 -->
        <el-form-item label="沟通风格" prop="communicationStyle">
          <el-input
              v-model="profileForm.communicationStyle"
              type="textarea"
              :rows="2"
              placeholder="请输入您的沟通风格"
          />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" @click="submitProfile" :loading="saving">
            保存画像
          </el-button>
          <el-button @click="loadProfile">刷新</el-button>
        </el-form-item>
      </el-form>
    </div>

    <AiAssistDialog
        v-if="!isModal || visible"
        v-model="introductionAssistVisible"
        title="AI 生成个人介绍"
        :generate="generateIntroduction"
        apply-label="填入画像表单"
        editable
        :max-length="500"
        @apply="applyIntroduction"
    />
    <el-dialog
        v-if="!isModal || visible"
        v-model="introductionReplaceVisible"
        title="确认替换个人介绍"
        width="min(600px, 94vw)"
        :close-on-click-modal="false"
        class="profile-modal"
        append-to-body
    >
      <div class="introduction-comparison">
        <section>
          <h4>当前个人介绍（原文）</h4>
          <p class="introduction-preview">{{ profileForm.introduction }}</p>
        </section>
        <section>
          <h4>即将填入的介绍</h4>
          <p class="introduction-preview">{{ pendingIntroduction }}</p>
        </section>
      </div>
      <p class="introduction-tip">确认仅替换表单内容，不会直接保存；之后仍需点击「保存画像」。</p>
      <template #footer>
        <el-button @click="introductionReplaceVisible = false">保留原文</el-button>
        <el-button type="primary" :disabled="loading || !!loadError || saving" @click="confirmIntroductionReplacement">
          确认替换
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, watch, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
import { getUserProfile, saveUserProfile, uploadAvatar } from '@/api/userProfileService'
import { getUser } from '@/api/authService'
import ProfileCompleteness from '@/components/ProfileCompleteness.vue'
import AiAssistDialog from '@/components/AiAssistDialog.vue'
import { generatePersonalIntroduction } from '@/api/aiAssistService'

// 弹窗模式属性
const props = defineProps({
  isModal: {
    type: Boolean,
    default: false
  },
  visible: {
    type: Boolean,
    default: false
  }
})

// 弹窗模式事件
const emit = defineEmits(['update:visible', 'saved'])

// 表单引用
const formRef = ref(null)

// 表单数据
const profileForm = reactive({
  id: null,
  userId: null,
  avatar: '',
  introduction: '',
  mbtiType: '',
  tags: '',
  interests: '',
  preferences: '',
  personalityTraits: '',
  communicationStyle: ''
})

// 验证规则
const rules = {
  mbtiType: [
    { required: true, message: '请选择MBTI类型', trigger: 'change' }
  ],
  tags: [
    { required: true, message: '请输入个人标签', trigger: 'blur' }
  ],
  introduction: [
    { max: 500, message: '个人介绍不能超过500字', trigger: ['blur', 'change'] }
  ]
}

// 加载状态
const saving = ref(false)
const loading = ref(false)
const loadError = ref('')
const introductionAssistVisible = ref(false)
const introductionReplaceVisible = ref(false)
const pendingIntroduction = ref('')
let disposed = false
let profileLoadVersion = 0

const closeIntroductionAssist = () => {
  introductionAssistVisible.value = false
  introductionReplaceVisible.value = false
  pendingIntroduction.value = ''
}

const canEditIntroduction = () => !disposed && !loading.value && !loadError.value && !saving.value
  && (!props.isModal || props.visible)

const openIntroductionAssist = () => {
  if (canEditIntroduction()) introductionAssistVisible.value = true
}

const generateIntroduction = signal => generatePersonalIntroduction({
  mbtiType: profileForm.mbtiType,
  tags: profileForm.tags,
  interests: profileForm.interests,
  preferences: profileForm.preferences,
  personalityTraits: profileForm.personalityTraits,
  communicationStyle: profileForm.communicationStyle
}, signal)

const fillIntroductionForm = text => {
  if (!canEditIntroduction()) return
  profileForm.introduction = text
  closeIntroductionAssist()
  ElMessage.success('已填入个人介绍，点击「保存画像」后才会生效')
}

const applyIntroduction = text => {
  if (!canEditIntroduction()) return
  if (typeof text !== 'string' || !text.trim() || text.length > 500) {
    ElMessage.warning('请将预览中的个人介绍调整为1至500字后再应用')
    return
  }
  if (profileForm.introduction) {
    pendingIntroduction.value = text
    introductionReplaceVisible.value = true
    return
  }
  fillIntroductionForm(text)
}

const confirmIntroductionReplacement = () => {
  if (!introductionReplaceVisible.value) return
  fillIntroductionForm(pendingIntroduction.value)
}

// 获取当前用户信息
const currentUser = getUser()

// 加载用户画像
const loadProfile = async () => {
  if (disposed) return
  if (!currentUser?.id) {
    ElMessage.error('请先登录')
    return
  }

  const loadVersion = ++profileLoadVersion
  closeIntroductionAssist()
  loading.value = true
  loadError.value = ''
  Object.assign(profileForm, {
    id: null, userId: currentUser.id, avatar: '', introduction: '', mbtiType: '', tags: '', interests: '',
    preferences: '', personalityTraits: '', communicationStyle: '',
  })
  try {
    const response = await getUserProfile(currentUser.id)
    if (disposed || loadVersion !== profileLoadVersion) return
    if (response.code === 200 && response.data) {
      Object.assign(profileForm, response.data, { introduction: response.data.introduction || '' })
    } else {
      // 如果用户画像不存在，初始化默认值
      Object.assign(profileForm, {
        userId: currentUser.id,
        introduction: '',
        mbtiType: '',
        tags: '',
        interests: '',
        preferences: '',
        personalityTraits: '',
        communicationStyle: ''
      })
    }
  } catch (error) {
    if (disposed || loadVersion !== profileLoadVersion) return
    if (Number(error.code || error.response?.status) !== 404) {
      loadError.value = '画像加载失败，请重新加载后编辑。'
    }
  } finally {
    if (!disposed && loadVersion === profileLoadVersion) loading.value = false
  }
}

// 保存伙伴画像
const submitProfile = async () => {
  if (disposed || !formRef.value || loading.value || loadError.value || saving.value) return

  // 验证表单
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid || disposed || (props.isModal && !props.visible)) {
    return
  }

  if (!currentUser?.id) {
    ElMessage.error('请先登录')
    return
  }

  // 设置用户ID
  profileForm.userId = currentUser.id

  saving.value = true
  try {
    // 先保存用户资料
    const response = await saveUserProfile(profileForm)
    if (disposed) return
    if (response.code === 200) {
      ElMessage.success('伙伴画像保存成功')
      // 更新本地用户信息
      Object.assign(profileForm, response.data)
      
      // 如果是弹窗模式，关闭弹窗并触发事件
      if (props.isModal) {
        emit('update:visible', false)
      }
      emit('saved', { ...profileForm })
    } else {
      ElMessage.error(response.message || '保存失败')
    }
  } catch (error) {
    if (disposed) return
    console.error('保存伙伴画像失败:', error)
    ElMessage.error('保存伙伴画像失败')
  } finally {
    if (!disposed) saving.value = false
  }
}

// 处理弹窗状态更新
const handleUpdateVisible = (val) => {
  if (!val) closeIntroductionAssist()
  emit('update:visible', val)
}

// 自定义上传头像方法
const customUploadAvatar = async (options) => {
  const { file } = options
  
  // 验证文件类型
  const validTypes = ['image/jpeg', 'image/png', 'image/gif', 'image/webp']
  if (!validTypes.includes(file.type)) {
    ElMessage.error('只能上传 JPG、PNG、GIF、WEBP 格式的图片')
    return
  }
  
  // 验证文件大小（不超过2MB）
  const maxSize = 2 * 1024 * 1024 // 2MB
  if (file.size > maxSize) {
    ElMessage.error('图片大小不能超过 2MB')
    return
  }
  
  try {
    // 显示上传提示
    const loading = ElMessage({
      message: '正在上传头像...',
      type: 'info',
      duration: 0
    })
    
    // 上传文件到服务器
    const uploadResponse = await uploadAvatar(file)
    
    // 关闭加载提示
    loading.close()
    if (disposed) return
    
    if (uploadResponse.code === 200 && uploadResponse.data) {
      // 获取上传后的URL
      const avatarUrl = uploadResponse.data.url || uploadResponse.data
      
      // 更新表单中的头像URL
      profileForm.avatar = avatarUrl
      
      ElMessage.success('头像上传成功')
    } else {
      ElMessage.error(uploadResponse.message || '头像上传失败')
    }
  } catch (error) {
    if (disposed) return
    console.error('上传头像失败:', error)
    ElMessage.error('头像上传失败')
  }
}

// 取消操作
const handleCancel = () => {
  closeIntroductionAssist()
  if (emit) {
    emit('update:visible', false)
  }
}

// 监听visible变化，当弹窗打开时重新加载数据
watch(() => props.visible, (newVal) => {
  if (newVal) {
    loadProfile()
  } else {
    profileLoadVersion += 1
    closeIntroductionAssist()
  }
}, { immediate: true })

// 初始化加载
onMounted(() => {
  if (!props.isModal) {
    loadProfile()
  }
})

onBeforeUnmount(() => {
  disposed = true
  profileLoadVersion += 1
  closeIntroductionAssist()
})
</script>

<style scoped>
.editor-completeness { margin-bottom: 24px; }
.introduction-field {
  width: 100%;
}

.introduction-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.introduction-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.introduction-comparison {
  display: grid;
  gap: 16px;
  max-height: 55vh;
  overflow-y: auto;
}

.introduction-comparison h4 {
  margin: 0 0 8px;
  color: var(--el-text-color-primary);
  font-size: 14px;
}

.introduction-preview {
  margin: 0;
  padding: 12px;
  border: 1px solid var(--el-border-color);
  border-radius: 10px;
  background: var(--el-fill-color-light);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.7;
}

.user-profile-editor {
  width: 100%;
}

:global(.profile-modal.el-dialog) {
  --el-dialog-padding-primary: 24px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
}

:global(.profile-modal .el-dialog__header) {
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--el-border-color);
}

:global(.profile-modal .el-dialog__title) {
  color: var(--el-text-color-primary);
  font-size: 18px;
  font-weight: 600;
}

:global(.profile-modal .el-dialog__footer) {
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid var(--el-border-color);
}

:global(.profile-modal .el-form-item),
.editor-content :deep(.el-form-item) {
  margin-bottom: 20px;
}

:global(.profile-modal .el-form-item__label),
.editor-content :deep(.el-form-item__label) {
  color: var(--el-text-color-regular);
  font-weight: 500;
}

:global(.profile-modal .el-textarea__inner),
.editor-content :deep(.el-textarea__inner) {
  padding: 10px 12px;
  border-radius: 10px;
  font-family: inherit;
}

:global(.profile-modal .el-button) {
  border-radius: 8px;
}

/* 内嵌模式样式 */
.editor-content {
  padding: 20px;
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  border: 1px solid var(--el-border-color);
  border-radius: 16px;
}

/* 玻璃态效果类 */
.glass-effect {
  background: rgba(15, 23, 42, 0.6);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 16px;
}
  .avatar-upload {
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  .avatar-uploader {
    display: inline-block;
    text-align: center;
  }

  .avatar {
    width: 80px;
    height: 80px;
    border-radius: 50%;
    object-fit: cover;
    border: 2px solid var(--el-border-color-dark);
  }

  .avatar-preview {
    width: 80px;
    height: 80px;
    border-radius: 50%;
    overflow: hidden;
    cursor: pointer;
    transition: all 0.3s;
  }

  .avatar-preview:hover {
    transform: scale(1.05);
    border-color: #0ea5e9;
  }

  .avatar-placeholder {
    width: 80px;
    height: 80px;
    border-radius: 50%;
    border: 2px dashed var(--el-border-color-dark);
    background: var(--el-fill-color-blank);
    display: flex;
    flex-direction: column;
    justify-content: center;
    align-items: center;
    cursor: pointer;
    transition: all 0.3s;
  }

  .avatar-placeholder:hover {
    border-color: #0ea5e9;
  }

  .avatar-uploader-icon {
    font-size: 28px;
    color: var(--el-text-color-secondary);
    width: 32px;
    height: 32px;
    text-align: center;
  }

  .upload-text {
    font-size: 12px;
    color: var(--el-text-color-secondary);
    margin-top: 4px;
  }

  .avatar-tip {
    margin-top: 8px;
    font-size: 12px;
    color: var(--el-text-color-secondary);
    text-align: center;
  }
</style>
