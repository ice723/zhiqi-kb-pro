import { createRouter, createWebHistory } from "vue-router";
import PublicLayout from "./layouts/PublicLayout.vue";
import AdminLayout from "./layouts/AdminLayout.vue";
import HomeView from "./views/HomeView.vue";
import MajorsView from "./views/MajorsView.vue";
import MajorDetailView from "./views/MajorDetailView.vue";
import PlansView from "./views/PlansView.vue";
import ScoresView from "./views/ScoresView.vue";
import NoticesView from "./views/NoticesView.vue";
import NoticeDetailView from "./views/NoticeDetailView.vue";
import FaqView from "./views/FaqView.vue";
import MessagesView from "./views/MessagesView.vue";
import ConsultView from "./views/ConsultView.vue";
import LoginView from "./views/LoginView.vue";
import AdminHomeView from "./views/admin/AdminHomeView.vue";
import AdminCrudView from "./views/admin/AdminCrudView.vue";
import AdminMessagesView from "./views/admin/AdminMessagesView.vue";
import AdminKbView from "./views/admin/AdminKbView.vue";

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/login", component: LoginView },
    {
      path: "/",
      component: PublicLayout,
      children: [
        { path: "", component: HomeView },
        { path: "majors", component: MajorsView },
        { path: "majors/:id", component: MajorDetailView },
        { path: "plans", component: PlansView },
        { path: "scores", component: ScoresView },
        { path: "notices", component: NoticesView },
        { path: "notices/:id", component: NoticeDetailView },
        { path: "faq", component: FaqView },
        { path: "messages", component: MessagesView },
        { path: "consult", component: ConsultView }
      ]
    },
    {
      path: "/admin",
      component: AdminLayout,
      children: [
        { path: "", component: AdminHomeView },
        { path: "majors", component: AdminCrudView, props: { kind: "majors" } },
        { path: "plans", component: AdminCrudView, props: { kind: "plans" } },
        { path: "scores", component: AdminCrudView, props: { kind: "scores" } },
        { path: "notices", component: AdminCrudView, props: { kind: "notices" } },
        { path: "faqs", component: AdminCrudView, props: { kind: "faqs" } },
        { path: "messages", component: AdminMessagesView },
        { path: "kb", component: AdminKbView }
      ]
    }
  ]
});

router.beforeEach((to) => {
  if (to.path.startsWith("/admin")) {
    if (!localStorage.getItem("token")) return "/login";
    if (localStorage.getItem("role") !== "ADMIN") return "/";
  }
  return true;
});

export default router;
