<template>
  <div>
    <div class="section-title">
      <h1>{{ title }}</h1>
      <el-button type="primary" @click="openCreate">新增</el-button>
    </div>
    <el-table :data="items" class="card">
      <el-table-column v-for="col in columns" :key="col.prop" :prop="col.prop" :label="col.label" />
      <el-table-column label="操作" width="160">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row.id)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="visible" :title="editingId ? '编辑' : '新增'" width="min(560px, 94vw)">
      <el-form label-position="top">
        <el-form-item v-for="field in fields" :key="field.prop" :label="field.label">
          <el-switch v-if="field.type === 'switch'" v-model="form[field.prop]" />
          <el-input v-else-if="field.type !== 'textarea'" v-model="form[field.prop]" />
          <el-input v-else v-model="form[field.prop]" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import api from "../../api";

const props = defineProps<{ kind: string }>();
const items = ref<any[]>([]);
const visible = ref(false);
const editingId = ref("");
const form = reactive<Record<string, any>>({});

const config: Record<string, any> = {
  majors: {
    title: "专业维护",
    columns: [
      { prop: "name", label: "专业" },
      { prop: "category", label: "类别" },
      { prop: "duration", label: "学制" },
      { prop: "tuition", label: "学费" },
      { prop: "source_note", label: "来源说明" }
    ],
    fields: [
      { prop: "name", label: "专业名称" },
      { prop: "college", label: "所属学院" },
      { prop: "hot", label: "首页推荐", type: "switch" },
      { prop: "category", label: "类别" },
      { prop: "duration", label: "学制" },
      { prop: "tuition", label: "学费" },
      { prop: "subjectRequirement", label: "选考要求" },
      { prop: "intro", label: "介绍", type: "textarea" },
      { prop: "sourceNote", label: "来源说明" },
      { prop: "sourceUrl", label: "来源链接" }
    ]
  },
  plans: {
    title: "招生计划维护",
    columns: [
      { prop: "year", label: "年份" },
      { prop: "province", label: "省份" },
      { prop: "subject_type", label: "科类" },
      { prop: "major_name", label: "专业" },
      { prop: "plan_count", label: "计划人数" },
      { prop: "source_note", label: "来源说明" }
    ],
    fields: [
      { prop: "year", label: "年份" },
      { prop: "province", label: "省份" },
      { prop: "subjectType", label: "科类" },
      { prop: "batchName", label: "批次" },
      { prop: "majorName", label: "专业" },
      { prop: "planCount", label: "计划人数" },
      { prop: "duration", label: "学制" },
      { prop: "tuition", label: "学费" },
      { prop: "subjectRequirement", label: "选考要求" },
      { prop: "sourceNote", label: "来源说明" },
      { prop: "sourceUrl", label: "来源链接" }
    ]
  },
  scores: {
    title: "分数线维护",
    columns: [
      { prop: "year", label: "年份" },
      { prop: "province", label: "省份" },
      { prop: "subject_type", label: "科类" },
      { prop: "major_name", label: "专业" },
      { prop: "min_score", label: "最低分" },
      { prop: "source_note", label: "来源说明" }
    ],
    fields: [
      { prop: "year", label: "年份" },
      { prop: "province", label: "省份" },
      { prop: "subjectType", label: "科类" },
      { prop: "batchName", label: "批次" },
      { prop: "majorName", label: "专业" },
      { prop: "controlLine", label: "省控线" },
      { prop: "minScore", label: "最低分" },
      { prop: "minRank", label: "最低位次" },
      { prop: "maxScore", label: "最高分" },
      { prop: "avgScore", label: "平均分" },
      { prop: "sourceNote", label: "来源说明" },
      { prop: "sourceUrl", label: "来源链接" }
    ]
  },
  notices: {
    title: "公告维护",
    columns: [
      { prop: "title", label: "标题" },
      { prop: "category", label: "类别" },
      { prop: "published_at", label: "日期" }
    ],
    fields: [
      { prop: "title", label: "标题" },
      { prop: "category", label: "类别" },
      { prop: "summary", label: "摘要" },
      { prop: "content", label: "正文", type: "textarea" },
      { prop: "publishedAt", label: "发布日期" },
      { prop: "sourceNote", label: "来源说明" },
      { prop: "sourceUrl", label: "来源链接" }
    ]
  },
  faqs: {
    title: "常见问题维护",
    columns: [
      { prop: "category", label: "分类" },
      { prop: "question", label: "问题" }
    ],
    fields: [
      { prop: "category", label: "分类" },
      { prop: "question", label: "问题" },
      { prop: "answer", label: "回答", type: "textarea" },
      { prop: "sortNo", label: "排序" }
    ]
  }
};

const title = computed(() => config[props.kind].title);
const columns = computed(() => config[props.kind].columns);
const fields = computed(() => config[props.kind].fields);

async function load() {
  const { data } = await api.get("/admin/" + props.kind);
  items.value = data;
}
function openCreate() {
  editingId.value = "";
  Object.keys(form).forEach((k) => delete form[k]);
  visible.value = true;
}
function openEdit(row: any) {
  editingId.value = row.id;
  Object.keys(form).forEach((k) => delete form[k]);
  form.name = row.name;
  form.controlLine = row.control_line;
  form.college = row.college;
  form.hot = Number(row.hot) === 1;
  form.category = row.category;
  form.duration = row.duration;
  form.tuition = row.tuition;
  form.subjectRequirement = row.subject_requirement;
  form.intro = row.intro;
  form.sourceNote = row.source_note;
  form.sourceUrl = row.source_url;
  form.year = row.year;
  form.province = row.province;
  form.subjectType = row.subject_type;
  form.batchName = row.batch_name;
  form.majorName = row.major_name;
  form.planCount = row.plan_count;
  form.minScore = row.min_score;
  form.minRank = row.min_rank;
  form.maxScore = row.max_score;
  form.avgScore = row.avg_score;
  form.title = row.title;
  form.summary = row.summary;
  form.content = row.content;
  form.publishedAt = row.published_at;
  form.question = row.question;
  form.answer = row.answer;
  form.sortNo = row.sort_no;
  visible.value = true;
}
async function save() {
  const payload = { ...form };
  try {
    if (editingId.value) await api.put(`/admin/${props.kind}/${editingId.value}`, payload);
    else await api.post(`/admin/${props.kind}`, payload);
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "保存失败，请检查必填项、日期和数字格式");
    return;
  }
  ElMessage.success("已保存");
  visible.value = false;
  await load();
}
async function remove(id: string) {
  const confirmed = await ElMessageBox.confirm("确认删除这条记录？", "删除确认", { type: "warning" })
    .then(() => true, () => false);
  if (!confirmed) return;
  await api.delete(`/admin/${props.kind}/${id}`);
  ElMessage.success("已删除");
  await load();
}
watch(() => props.kind, () => { visible.value = false; load(); });
onMounted(load);
</script>
