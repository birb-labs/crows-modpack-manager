import { mount } from "svelte";
import App from "./App.svelte";
import { native } from "./lib/api";
import "./theme.css";

mount(App, { target: document.getElementById("app")!, props: { api: native } });
